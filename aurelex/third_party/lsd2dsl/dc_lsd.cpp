// Dictionary Client: Lingvo .lsd/.lud -> DSL converter built on lsd2dsl
// (MIT, https://github.com/nongeneric/lsd2dsl). The engine has no LSD reader, so
// a .lsd is decoded once into an app-owned cache folder as <stem>.dsl (+ its
// overlay resources in <stem>.dsl.files/) and that DSL is what the engine
// indexes. The user's .lsd is only ever read.
#include "dc_lsd.h"

#include "common/BitStream.h"
#include "common/DslWriter.h"
#include "common/CommonTools.h"
#include "lingvo/ArticleHeading.h"
#include "lingvo/lsd.h"

#include <filesystem>
#include <fstream>
#include <stdexcept>
#include <string>
#include <cstring>

namespace fs = std::filesystem;

static void copyOut(char *dst, int len, const std::string &s) {
    if (!dst || len <= 0) return;
    const size_t n = std::min(s.size(), size_t(len - 1));
    std::memcpy(dst, s.data(), n);
    dst[n] = 0;
}

extern "C" int dc_lsd_version(const char *lsdPath) {
    try {
        common::FileStream ras(fs::u8path(lsdPath));
        common::BitStreamAdapter bstr(&ras);
        lingvo::LSDDictionary reader(&bstr);
        return int(reader.header().version);
    } catch (...) {
        return -1;
    }
}

extern "C" int dc_lsd_to_dsl(const char *lsdPath, const char *outDir, char *outDsl, int outDslLen,
                             char *err, int errLen) {
    try {
        const fs::path lsd = fs::u8path(lsdPath);
        const fs::path out = fs::u8path(outDir);
        fs::create_directories(out);
        const std::string stem = lsd.stem().u8string();
        const fs::path dslPath = out / fs::u8path(stem + ".dsl");
        const fs::path stamp = out / fs::u8path(stem + ".dsl.dcstamp");

        // Reuse an earlier conversion while the source is unchanged.
        const std::string want = std::to_string((unsigned long long)fs::file_size(lsd)) + ":"
            + std::to_string((long long)fs::last_write_time(lsd).time_since_epoch().count());
        {
            std::ifstream s(stamp);
            std::string have;
            if (s && std::getline(s, have) && have == want && fs::exists(dslPath)) {
                copyOut(outDsl, outDslLen, dslPath.u8string());
                return 0;
            }
        }

        common::FileStream ras(lsd);
        common::BitStreamAdapter bstr(&ras);
        lingvo::LSDDictionary reader(&bstr);
        const auto &header = reader.header();
        if (!reader.supported()) {
            char v[32];
            snprintf(v, sizeof v, "%x", header.version);
            throw std::runtime_error(std::string("unsupported Lingvo LSD version ") + v);
        }

        fs::remove(stamp);   // a decode cut short leaves no stamp -> redone next time

        auto overlay = reader.readOverlayHeadings();
        if (!overlay.empty()) {
            const fs::path res = out / fs::u8path(stem + ".dsl.files");
            fs::create_directories(res);
            for (const auto &h : overlay) {
                std::vector<uint8_t> entry = reader.readOverlayEntry(h);
                std::string name = toUtf8(h.name);
                for (auto &c : name)
                    if (c == '/' || c == '\\') c = '_';
                std::ofstream f(res / fs::u8path(name), std::ios::binary);
                f.write(reinterpret_cast<const char *>(entry.data()), std::streamsize(entry.size()));
            }
        }

        auto headings = reader.readHeadings();
        if (headings.size() != header.entriesCount)
            throw std::runtime_error("LSD decoding error (heading count mismatch)");
        lingvo::collapseVariants(headings);

        {
            dsl::Writer writer(out, stem);
            const std::u16string anno = reader.annotation();
            if (!anno.empty()) writer.setAnnotation(anno);
            writer.setName(reader.name());
            writer.setLanguage(header.sourceLanguage, header.targetLanguage);
            auto icon = reader.icon();
            if (!icon.empty()) writer.setIcon(icon);
            writer.writeNewLine();
            lingvo::foreachReferenceSet(headings, [&](auto first, auto last) {
                for (auto it = first; it != last; ++it) writer.writeHeading(it->dslText());
                writer.writeArticle(reader.readArticle(first->articleReference()));
            }, false);
        }
        std::ofstream(stamp) << want << "\n";
        copyOut(outDsl, outDslLen, dslPath.u8string());
        return 0;
    } catch (const std::exception &e) {
        copyOut(err, errLen, e.what());
        return -1;
    } catch (...) {
        copyOut(err, errLen, "unknown error");
        return -1;
    }
}
