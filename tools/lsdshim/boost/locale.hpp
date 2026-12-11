#pragma once
// Dictionary Client shim: the only boost::locale use in lsd2dsl is UTF-8 <-> UTF-16.
#include <string>
namespace boost { namespace locale { namespace conv {
template<class To, class From> std::basic_string<To> utf_to_utf(const std::basic_string<From>& s);
template<> inline std::string utf_to_utf<char, char16_t>(const std::u16string& s) {
    std::string o; o.reserve(s.size()*3);
    for (size_t i=0;i<s.size();++i){ uint32_t c=s[i];
        if (c>=0xD800&&c<0xDC00&&i+1<s.size()&&s[i+1]>=0xDC00&&s[i+1]<0xE000){c=0x10000+((c-0xD800)<<10)+(s[i+1]-0xDC00);++i;}
        else if (c>=0xD800&&c<0xE000) c=0xFFFD;
        if(c<0x80)o+=char(c);else if(c<0x800){o+=char(0xC0|(c>>6));o+=char(0x80|(c&63));}
        else if(c<0x10000){o+=char(0xE0|(c>>12));o+=char(0x80|((c>>6)&63));o+=char(0x80|(c&63));}
        else{o+=char(0xF0|(c>>18));o+=char(0x80|((c>>12)&63));o+=char(0x80|((c>>6)&63));o+=char(0x80|(c&63));}}
    return o; }
template<> inline std::u16string utf_to_utf<char16_t, char>(const std::string& s) {
    std::u16string o; size_t i=0,n=s.size(); const unsigned char*p=(const unsigned char*)s.data();
    while(i<n){uint32_t c=p[i];int k=0;
        if(c<0x80)k=0;else if((c>>5)==6){c&=31;k=1;}else if((c>>4)==14){c&=15;k=2;}else if((c>>3)==30){c&=7;k=3;}else{o+=u'\uFFFD';++i;continue;}
        ++i; bool bad=false;
        for(int j=0;j<k;++j){if(i>=n||(p[i]>>6)!=2){bad=true;break;}c=(c<<6)|(p[i]&63);++i;}
        if(bad){o+=u'\uFFFD';continue;}
        if(c>=0x10000){c-=0x10000;o+=char16_t(0xD800+(c>>10));o+=char16_t(0xDC00+(c&1023));}else o+=char16_t(c);}
    return o; }
}}}
