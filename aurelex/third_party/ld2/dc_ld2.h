#pragma once
// Dictionary Client 0.0.11: Lingoes LD2 -> StarDict (HTML) converter.
// Port of kdictionary-lingoes (C) 2013-2015 Symeon Huang, GPLv3, itself based
// on Xiaoyun Zhu's LingoesLd2Reader analysis (MIT).
#ifdef __cplusplus
extern "C" {
#endif
/// Decodes ld2Path into outDir/<stem>.{ifo,idx,dict} (reused while the source
/// is unchanged). Returns 0 and the .ifo path in outIfo, or -1 and a message.
/// The source file is only read.
int dc_ld2_to_stardict(const char *ld2Path, const char *outDir, char *outIfo, int outIfoLen,
                       char *err, int errLen);
#ifdef __cplusplus
}
#endif
