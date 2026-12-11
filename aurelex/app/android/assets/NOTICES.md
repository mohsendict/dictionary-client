# Notices

## Dictionary Client

Dictionary Client (package com.mohsen.dictionaryclient) is a modified version of
Aurelex by Maxim Mozgovoy (https://github.com/rg-software/aurelex), built on the
goldendict-ng dictionary engine (https://github.com/xiaoyifang/goldendict-ng).
Modifications (2026): all goldendict-ng file formats enabled, speaker button with
dictionary audio / Android TextToSpeech, storage-location setting, new app name.
It is distributed under the same GNU GPL version 3 or later.

## Project

Aurelex — an offline dictionary for Android.
Copyright (C) 2026 Maxim Mozgovoy

This program is free software: you can redistribute it and/or modify it under
the terms of the GNU General Public License as published by the Free Software
Foundation, either version 3 of the License, or (at your option) any later
version.

This program is distributed in the hope that it will be useful, but WITHOUT ANY
WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
PARTICULAR PURPOSE. See the GNU General Public License for more details.

You should have received a copy of the GNU General Public License along with
this program. If not, see <https://www.gnu.org/licenses/>.

The full license text is in [`LICENSE`](LICENSE).

## Third-party components

Aurelex is built from, links against, or redistributes the components below.
Each remains under its own license; nothing here changes those terms.

The Corresponding Source for the GPL-licensed components Aurelex compiles in is
this repository together with the exact upstream revision it pins — see
[`docs/ENGINE.md`](docs/ENGINE.md) and the `engine/` submodule.

| Component | Version | License | Notes |
|---|---|---|---|
| [goldendict-ng](https://github.com/xiaoyifang/goldendict-ng) engine | pinned tag (see `docs/ENGINE.md`) | GPL-3.0-or-later | Selected sources are compiled into `carve/`; the submodule keeps its own `LICENSE.txt` and copyright notices. |
| [Qt](https://www.qt.io/) | 6.9.3 | LGPL-3.0 (or GPL-3.0 / commercial) | Modules used: Core, Gui, Widgets, Xml, Concurrent, Network, Qml, Quick, QuickControls2, WebView. Qt is dynamically linked. |
| [Xapian](https://xapian.org/) (xapian-core) | 1.4.22 | GPL-2.0-or-later | Full-text search index. |
| [zlib](https://zlib.net/) | per vcpkg baseline `2026.07.29` | Zlib | Deflate; used by the dictionary formats and the engine. |
| [bzip2](https://sourceware.org/bzip2/) | per vcpkg baseline `2026.07.29` | bzip2-1.0.6 (BSD-like) | Compression. |
| [XZ Utils](https://tukaani.org/xz/) (liblzma) | per vcpkg baseline `2026.07.29` | Public domain | LZMA compression (dictzip). Newer upstream releases are 0BSD. |
| [LZO](https://www.oberhumer.com/opensource/lzo/) (liblzo2) | per vcpkg baseline `2026.07.29` | GPL-2.0-or-later | Compression. |
| [{fmt}](https://fmt.dev/) | per vcpkg baseline `2026.07.29` | MIT | Formatting. |
| [OpenSSL](https://www.openssl.org/) | 3.1.8 | Apache-2.0 | Prebuilt libraries vendored under `app/openssl/` for Qt's Android TLS backend. Provenance and digests in [`app/openssl/README.md`](app/openssl/README.md). |

Versions marked "per vcpkg baseline" are resolved by the pinned
[vcpkg](https://github.com/microsoft/vcpkg) baseline recorded in
`.github/workflows/release-qt.yml`; the license is stable across the versions
that baseline selects. The full license text for each is available from the
linked upstream project.

### Additional libraries linked by Dictionary Client

- libzim 9.2.3 — GPL-2.0-or-later (ZIM reader)
- ICU — Unicode License (ZIM)
- zstd — BSD-3-Clause; xz/liblzma — 0BSD/public domain; LZO 2 — GPL-2.0-or-later
- bzip2 — bzip2 license; zlib — zlib license
- EB library (libeb) — BSD-3-Clause (EPWING)
- Hunspell 1.7.2 — MPL-1.1/GPL-2.0/LGPL-2.1 tri-license (morphology)
- libogg, libvorbis — BSD-3-Clause (Lingvo LSA audio)
- {fmt} 11.2.0 — MIT
- GNU libiconv 1.17 — LGPL-2.1-or-later (legacy codepages for BGL, DSL, dictd, XDXF, SDict, EPWING), linked statically; source: https://ftp.gnu.org/pub/gnu/libiconv/libiconv-1.17.tar.gz. As the whole app is GPL-3.0 and its source is available, the LGPL relinking terms are met.
- Lingoes LD2 reader (third_party/ld2/dc_ld2.cpp): a port of kdictionary-lingoes, Copyright (C) 2013-2015 Symeon Huang, GPL-3.0-or-later, https://github.com/librehat/kdictionary-lingoes (format analysis by Xiaoyun Zhu, LingoesLd2Reader, MIT). Full licence text: LICENSE-kdictionary-lingoes.txt (GPLv3, the same licence as this app).
- lsd2dsl (Lingvo LSD/LUD decoder, lib/lingvo + lib/common, trimmed; boost replaced by small shims) — MIT, https://github.com/nongeneric/lsd2dsl

#### lsd2dsl license

```
MIT License

Copyright (c) 2017 Vladimir Mokhovikov

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Platform components (not distributed)

- **Android System WebView** (Chromium) renders dictionary articles. It is a
  component of the device's operating system, not redistributed with Aurelex.
- **AndroidX / Android platform libraries** are used by the app at run time as
  provided by the OS and the Android SDK; their licenses travel with the SDK.

## Dictionary data (downloaded, not bundled)

The dictionaries offered in the built-in catalog are derived from Wiktionary
(by way of [kaikki.org](https://kaikki.org)) and are licensed
**CC BY-SA 4.0**. Aurelex downloads them on the user's explicit request and does
not bundle them in the app; each catalog entry carries its attribution and
license. The conversion tooling in `scripts/` is part of this repository.

## Reporting

If you believe a component's attribution or license is missing or incorrect,
please open an issue.
