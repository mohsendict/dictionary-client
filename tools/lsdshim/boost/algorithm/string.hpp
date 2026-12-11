#pragma once
#include <string>
#include <algorithm>
#include <cctype>
namespace boost { namespace algorithm { inline void trim(std::string& s){ auto ns=[](unsigned char c){return !std::isspace(c);}; s.erase(s.begin(),std::find_if(s.begin(),s.end(),ns)); s.erase(std::find_if(s.rbegin(),s.rend(),ns).base(),s.end()); } } }
