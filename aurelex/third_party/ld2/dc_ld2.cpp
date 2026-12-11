// Dictionary Client 0.0.11: Lingoes LD2 reader.
//
// Format walk ported from kdictionary-lingoes/lingoes.cpp
//   Copyright (C) 2013-2015 by Symeon Huang <hzwhuang@gmail.com>, GPLv3+
// which follows Xiaoyun Zhu's LingoesLd2Reader (MIT). Rewritten without Qt:
// zlib for the deflate streams, iconv for the text encodings, bounds-checked
// reads, per-file encoding detection, and StarDict ('h' = HTML) output so the
// engine renders the Lingoes markup instead of a stripped one-line text.
#include "dc_ld2.h"

#include <zlib.h>
#include <iconv.h>
#include <sys/stat.h>
#include <algorithm>
#include <cctype>
#include <cerrno>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <stdexcept>
#include <string>
#include <vector>

namespace {

struct Fail : std::runtime_error { using std::runtime_error::runtime_error; };

uint32_t le32(const std::string &b, size_t pos)
{
  if (pos + 4 > b.size()) throw Fail("truncated file");
  const unsigned char *p = reinterpret_cast<const unsigned char *>(b.data()) + pos;
  return uint32_t(p[0]) | uint32_t(p[1]) << 8 | uint32_t(p[2]) << 16 | uint32_t(p[3]) << 24;
}

void inflateOne(const std::string &src, size_t off, size_t len, std::string &out)
{
  if (off > src.size() || len > src.size() - off) throw Fail("deflate stream outside file");
  z_stream z{};
  if (inflateInit2(&z, 15 + 32) != Z_OK) throw Fail("zlib init");
  z.next_in = reinterpret_cast<Bytef *>(const_cast<char *>(src.data() + off));
  z.avail_in = uInt(len);
  char buf[65536];
  int rc;
  do {
    z.next_out = reinterpret_cast<Bytef *>(buf);
    z.avail_out = sizeof buf;
    rc = inflate(&z, Z_NO_FLUSH);
    if (rc != Z_OK && rc != Z_STREAM_END && rc != Z_BUF_ERROR) { inflateEnd(&z); throw Fail("corrupt deflate stream"); }
    out.append(buf, sizeof buf - z.avail_out);
    if (rc == Z_BUF_ERROR && z.avail_in == 0) break;
  } while (rc != Z_STREAM_END);
  inflateEnd(&z);
}

// Strict conversion; false on any invalid sequence.
bool conv(const char *from, const std::string &in, std::string &out)
{
  out.clear();
  if (in.empty()) return true;
  iconv_t cd = iconv_open("UTF-8", from);
  if (cd == (iconv_t)-1) return false;
  std::vector<char> o(in.size() * 4 + 16);
  char *ip = const_cast<char *>(in.data());
  size_t il = in.size();
  char *op = o.data();
  size_t ol = o.size();
  const size_t r = iconv(cd, &ip, &il, &op, &ol);
  iconv_close(cd);
  if (r == size_t(-1) || il != 0) return false;
  out.assign(o.data(), o.size() - ol);
  return true;
}

bool plausible(const std::string &u)
{
  for (unsigned char c : u)
    if (c < 0x20 && c != '\t' && c != '\n' && c != '\r' && c != 0x1e && c != 0x1f) return false;
  return true;
}

// Picks one encoding for a set of byte strings: UTF-16 when NULs are common,
// else strict UTF-8, else the legacy CJK/Western codepages Lingoes used.
const char *detect(const std::vector<std::string> &samples)
{
  size_t total = 0, nulEven = 0, nulOdd = 0;
  for (const auto &s : samples)
    for (size_t i = 0; i < s.size(); ++i) {
      ++total;
      if (s[i] == 0) (i % 2 ? nulOdd : nulEven)++;
    }
  std::vector<const char *> order;
  if (total && (nulOdd + nulEven) * 8 > total)
    order = nulOdd >= nulEven ? std::vector<const char *>{"UTF-16LE", "UTF-16BE"}
                              : std::vector<const char *>{"UTF-16BE", "UTF-16LE"};
  for (const char *e : {"UTF-8", "UTF-16LE", "GB18030", "BIG5", "EUC-JP", "EUC-KR", "CP1252"}) order.push_back(e);
  std::string u;
  for (const char *e : order) {
    bool ok = true;
    for (const auto &s : samples)
      if (!conv(e, s, u) || !plausible(u)) { ok = false; break; }
    if (ok) return e;
  }
  return "CP1252";
}

std::string htmlEscape(const std::string &s)
{
  std::string o;
  o.reserve(s.size());
  for (char c : s) {
    switch (c) {
    case '<': o += "&lt;"; break;
    case '>': o += "&gt;"; break;
    case '&': o += "&amp;"; break;
    default: o += c;
    }
  }
  return o;
}

// Lingoes "XML" -> HTML. CDATA payloads are HTML already (Lingoes stores
// rich entries there); bare text between Lingoes tags is escaped. Lingoes'
// own one-letter tags become spans/divs, separators 0x1e/0x1f become breaks.
std::string toHtml(const std::string &x)
{
  std::string o;
  size_t i = 0;
  while (i < x.size()) {
    if (x.compare(i, 9, "<![CDATA[") == 0) {
      const size_t e = x.find("]]>", i + 9);
      const size_t stop = e == std::string::npos ? x.size() : e;
      o.append(x, i + 9, stop - i - 9);
      i = e == std::string::npos ? x.size() : e + 3;
    } else if (x[i] == '<') {
      const size_t e = x.find('>', i);
      if (e == std::string::npos) { o += htmlEscape(x.substr(i)); break; }
      std::string tag = x.substr(i + 1, e - i - 1);
      const bool close = !tag.empty() && tag[0] == '/';
      if (close) tag.erase(0, 1);
      std::string name = tag.substr(0, tag.find_first_of(" \t/"));
      // Lingoes' own tags: one ASCII capital (C F H I N ...) or a non-ASCII
      // name such as <Ò> (Latin-1 bytes in the original markup).
      bool nonAscii = false;
      for (unsigned char c : name) if (c >= 0x80) nonAscii = true;
      const bool known = nonAscii || (name.size() == 1 && name[0] >= 'A' && name[0] <= 'Z');
      const bool selfClose = !tag.empty() && tag.back() == '/';
      static const char *voidTags[] = {"br", "hr", "img", "wbr", "BR", "HR", "IMG"};
      bool isVoid = false;
      for (const char *v : voidTags) if (name == v) isVoid = true;
      if (selfClose && !isVoid) {
        // Lingoes separators such as <u /> would open an element in HTML
        // (and underline the rest of the entry); render them as a divider.
        if (name == "u") o += " &middot; ";
      } else if (name == "x" && !close) {
        // <x K="#880088"> = coloured text.
        const size_t k = tag.find("K=\"");
        std::string col = k == std::string::npos ? "" : tag.substr(k + 3, tag.find('"', k + 3) - k - 3);
        bool okc = !col.empty() && col.size() <= 9;
        for (char c : col) if (!(std::isalnum((unsigned char)c) || c == '#')) okc = false;
        o += okc ? "<span style=\"color:" + col + "\">" : "<span>";
      } else if (name == "x" || name == "g" || name == "h") {
        o += close ? "</span>" : "<span class=\"ld2" + name + "\">";
      } else if (known) {
        if (name == "N" || name == "M" || name == "L" || name == "F") o += close ? "</div>" : "<div class=\"ld2" + name + "\">";
        else o += close ? "</span>" : "<span class=\"ld2" + name + "\">";
      } else {
        o.append(x, i, e - i + 1); // HTML tag outside CDATA: keep
      }
      i = e + 1;
    } else {
      const size_t e = x.find('<', i);
      const size_t stop = e == std::string::npos ? x.size() : e;
      o += htmlEscape(x.substr(i, stop - i));
      i = stop;
    }
  }
  std::string r;
  r.reserve(o.size());
  for (char c : o) {
    if (c == '\x1e' || c == '\x1f') r += "<br>";
    else if (c == '\n') r += "<br>";
    else if (c != '\r') r += c;
  }
  return r;
}

struct Entry { std::string word, html; };

std::string stem(const std::string &path)
{
  std::string f = path.substr(path.find_last_of('/') + 1);
  const size_t dot = f.find_last_of('.');
  return dot == std::string::npos ? f : f.substr(0, dot);
}

bool upToDate(const std::string &src, const std::string &stamp, const std::string &want)
{
  std::ifstream s(stamp);
  std::string have;
  std::getline(s, have);
  (void)src;
  return have == want;
}

void mkdirs(const std::string &d)
{
  std::string cur;
  for (size_t i = 0; i <= d.size(); ++i) {
    if (i == d.size() || d[i] == '/') {
      if (!cur.empty()) mkdir(cur.c_str(), 0700);
    }
    if (i < d.size()) cur += d[i];
  }
}

std::vector<Entry> readLd2(const std::string &b)
{
  // "?LD2" and "?LDF" (Lingoes 2.x dictionary/source-compiled variants) and
  // "?LDX" share the layout below.
  if (b.size() < 0x60 || (b.compare(1, 3, "LD2") != 0 && b.compare(1, 3, "LDF") != 0
                          && b.compare(1, 3, "LDX") != 0))
    throw Fail("not a Lingoes LD2 file");
  const size_t offsetData = size_t(le32(b, 0x5C)) + 0x60;
  if (b.size() <= offsetData) throw Fail("file holds no dictionary");
  const uint32_t dtype = le32(b, offsetData);
  const size_t offsetWithInfo = size_t(le32(b, offsetData + 4)) + offsetData + 12;
  size_t base;
  if (dtype == 3) base = offsetData;
  else if (b.size() > offsetWithInfo - 0x1C) base = offsetWithInfo;
  else throw Fail("file holds no dictionary");

  const size_t limit = size_t(le32(b, base + 4)) + base + 8;
  const size_t offsetIndex = base + 0x1C;
  const size_t offsetCompHeader = size_t(le32(b, base + 8)) + offsetIndex;
  const size_t wordsIndexLen = le32(b, base + 12);
  const size_t wordsLen = le32(b, base + 16);
  if (limit > b.size() || offsetCompHeader >= limit) throw Fail("bad dictionary header");

  std::vector<size_t> streams;
  size_t pos = offsetCompHeader + 8;
  size_t off = le32(b, pos);
  pos += 4;
  while (off + pos < limit) {
    off = le32(b, pos);
    streams.push_back(off);
    pos += 4;
  }
  const size_t start = pos;
  std::string data;
  size_t last = start;
  for (size_t rel : streams) {
    const size_t o = start + rel;
    if (o < last) throw Fail("bad stream table");
    inflateOne(b, last, o - last, data);
    last = o;
  }
  if (data.empty()) throw Fail("no data after decompression");

  const size_t offDefs = wordsIndexLen;
  const size_t offXml = wordsIndexLen + wordsLen;
  if (offXml > data.size() || offDefs < 20) throw Fail("bad inflated layout");
  const long total = long(offDefs / 10) - 1;

  struct Idx { uint32_t w, x; unsigned flags, refs; uint32_t wEnd, xEnd; };
  auto idx = [&](long i) {
    const size_t p = size_t(i) * 10;
    if (p + 18 > data.size()) throw Fail("index outside data");
    Idx r;
    r.w = le32(data, p); r.x = le32(data, p + 4);
    r.flags = (unsigned char)data[p + 8]; r.refs = (unsigned char)data[p + 9];
    r.wEnd = le32(data, p + 10); r.xEnd = le32(data, p + 14);
    return r;
  };
  auto slice = [&](size_t a, size_t e) -> std::string {
    if (a > e || e > data.size()) return std::string();
    return data.substr(a, e - a);
  };
  // Raw bytes of entry i: word, and the xml parts (own + referenced).
  auto raw = [&](long i, std::string &word, std::vector<std::string> &xml) {
    Idx r = idx(i);
    size_t wp = r.w;
    xml.clear();
    xml.push_back(slice(offXml + r.x, offXml + r.xEnd));
    for (unsigned k = 0; k < r.refs; ++k) {
      const long ref = long(le32(data, offDefs + wp));
      if (ref >= 0 && ref < total) {
        const Idx rr = idx(ref);
        xml.push_back(slice(offXml + rr.x, offXml + rr.xEnd));
      }
      wp += 4;
    }
    word = slice(offDefs + wp, offDefs + r.wEnd);
  };

  std::vector<std::string> ws, xs;
  {
    std::string w;
    std::vector<std::string> x;
    const long step = std::max(1L, total / 200);
    for (long i = 0; i < total; i += step) {
      raw(i, w, x);
      ws.push_back(w);
      for (auto &s : x) if (!s.empty()) { xs.push_back(s.substr(0, 4096)); break; }
    }
  }
  const char *wEnc = detect(ws);
  const char *xEnc = detect(xs);

  std::vector<Entry> out;
  out.reserve(size_t(std::max(0L, total)));
  std::string w, u;
  std::vector<std::string> x;
  for (long i = 0; i < total; ++i) {
    raw(i, w, x);
    Entry e;
    if (!conv(wEnc, w, e.word)) conv("CP1252", w, e.word);
    while (!e.word.empty() && (e.word.back() == ' ' || e.word.back() == '\0')) e.word.pop_back();
    if (e.word.empty()) continue;
    for (size_t k = 0; k < x.size(); ++k) {
      if (x[k].empty()) continue;
      if (!conv(xEnc, x[k], u)) conv("CP1252", x[k], u);
      if (!e.html.empty()) e.html += "<hr>";
      e.html += toHtml(u);
    }
    if (e.html.empty()) continue;
    out.push_back(std::move(e));
  }
  if (out.empty()) throw Fail("no entries could be read");
  return out;
}

int asciiCaseCmp(const std::string &a, const std::string &b)
{
  const size_t n = std::min(a.size(), b.size());
  for (size_t i = 0; i < n; ++i) {
    int ca = (unsigned char)a[i], cb = (unsigned char)b[i];
    if (ca >= 'A' && ca <= 'Z') ca += 32;
    if (cb >= 'A' && cb <= 'Z') cb += 32;
    if (ca != cb) return ca - cb;
  }
  return int(a.size()) - int(b.size());
}

void put32be(std::string &s, uint32_t v)
{
  s += char(v >> 24); s += char(v >> 16); s += char(v >> 8); s += char(v);
}

} // namespace

extern "C" int dc_ld2_to_stardict(const char *ld2Path, const char *outDir, char *outIfo, int outIfoLen,
                                  char *err, int errLen)
{
  auto fail = [&](const std::string &m) {
    if (err && errLen > 0) { std::snprintf(err, size_t(errLen), "%s", m.c_str()); }
    return -1;
  };
  try {
    const std::string src(ld2Path), dir(outDir);
    struct stat st{};
    if (stat(src.c_str(), &st) != 0) return fail("cannot read file");
    const std::string name = stem(src);
    const std::string base = dir + "/" + name;
    const std::string ifo = base + ".ifo";
    const std::string want = "dc-ld2-1 " + std::to_string(st.st_size) + " " + std::to_string(st.st_mtime);
    if (upToDate(src, base + ".stamp", want) && stat(ifo.c_str(), &st) == 0) {
      std::snprintf(outIfo, size_t(outIfoLen), "%s", ifo.c_str());
      return 0;
    }
    std::ifstream in(src, std::ios::binary);
    if (!in) return fail("cannot open file");
    std::string bytes((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
    std::vector<Entry> entries = readLd2(bytes);
    bytes.clear();
    bytes.shrink_to_fit();
    std::stable_sort(entries.begin(), entries.end(), [](const Entry &a, const Entry &b) {
      const int c = asciiCaseCmp(a.word, b.word);
      return c != 0 ? c < 0 : a.word < b.word;
    });
    mkdirs(dir);
    std::string idx;
    {
      std::ofstream dict(base + ".dict", std::ios::binary | std::ios::trunc);
      uint64_t off = 0;
      for (const auto &e : entries) {
        dict.write(e.html.data(), std::streamsize(e.html.size()));
        idx += e.word;
        idx += '\0';
        put32be(idx, uint32_t(off));
        put32be(idx, uint32_t(e.html.size()));
        off += e.html.size();
        if (off > 0xFFFFFFFFull) throw Fail("dictionary too large");
      }
      if (!dict) throw Fail("cannot write converted dictionary");
    }
    {
      std::ofstream f(base + ".idx", std::ios::binary | std::ios::trunc);
      f.write(idx.data(), std::streamsize(idx.size()));
      if (!f) throw Fail("cannot write converted index");
    }
    {
      std::ofstream f(ifo, std::ios::binary | std::ios::trunc);
      f << "StarDict's dict ifo file\nversion=2.4.2\n"
        << "wordcount=" << entries.size() << "\n"
        << "idxfilesize=" << idx.size() << "\n"
        << "bookname=" << name << "\n"
        << "description=Converted from Lingoes LD2 by Dictionary Client\n"
        << "sametypesequence=h\n";
      if (!f) throw Fail("cannot write converted header");
    }
    { std::ofstream s(base + ".stamp"); s << want << "\n"; }
    std::snprintf(outIfo, size_t(outIfoLen), "%s", ifo.c_str());
    return 0;
  } catch (const std::exception &e) {
    return fail(e.what());
  }
}

#ifdef DC_LD2_MAIN
int main(int argc, char **argv)
{
  if (argc < 3) { std::fprintf(stderr, "usage: %s file.ld2 outdir\n", argv[0]); return 2; }
  char ifo[4096], err[1024];
  if (dc_ld2_to_stardict(argv[1], argv[2], ifo, sizeof ifo, err, sizeof err) != 0) { std::fprintf(stderr, "ERR %s\n", err); return 1; }
  std::printf("%s\n", ifo);
  return 0;
}
#endif
