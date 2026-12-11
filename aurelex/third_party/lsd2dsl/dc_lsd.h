#pragma once
// Dictionary Client: Lingvo LSD/LUD -> DSL (lsd2dsl, MIT).
#ifdef __cplusplus
extern "C" {
#endif
/// Header version of an LSD/LUD file (e.g. 0x151005 for x6), or -1.
int dc_lsd_version(const char *lsdPath);
/// Decodes lsdPath into outDir/<stem>.dsl (reused while the source is
/// unchanged). Returns 0 and the DSL path in outDsl, or -1 and a message in err.
int dc_lsd_to_dsl(const char *lsdPath, const char *outDir, char *outDsl, int outDslLen, char *err, int errLen);
#ifdef __cplusplus
}
#endif
