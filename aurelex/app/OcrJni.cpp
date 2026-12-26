// Dictionary Client: Tesseract OCR bridge for OcrEngine.nativeRecognize (Java).
// Takes an ARGB_8888 Android Bitmap (bytes R,G,B,A), returns one recognized
// word per line: "text\tleft\ttop\tright\tbottom" (bitmap pixels), or "ERR:...".
#if defined(__ANDROID__)
#include <jni.h>
#include <android/bitmap.h>
#include <android/log.h>

#include <tesseract/baseapi.h>
#include <tesseract/resultiterator.h>

#include <memory>
#include <mutex>
#include <string>

namespace {
std::mutex g_ocrMutex;
std::unique_ptr< tesseract::TessBaseAPI > g_api;
std::string g_apiKey;

std::string jstr( JNIEnv * env, jstring s )
{
  if ( !s )
    return {};
  const char * c = env->GetStringUTFChars( s, nullptr );
  std::string out = c ? c : "";
  if ( c )
    env->ReleaseStringUTFChars( s, c );
  return out;
}

void sanitize( std::string & s )
{
  for ( char & ch : s )
    if ( ch == '\t' || ch == '\n' || ch == '\r' )
      ch = ' ';
}
} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_org_aurelex_pocket_dictionary_OcrEngine_nativeRecognize( JNIEnv * env, jclass, jobject bitmap,
                                                               jstring jdir, jstring jlangs )
{
  const std::string dir   = jstr( env, jdir );
  const std::string langs = jstr( env, jlangs );

  AndroidBitmapInfo info{};
  if ( AndroidBitmap_getInfo( env, bitmap, &info ) != ANDROID_BITMAP_RESULT_SUCCESS
       || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 )
    return env->NewStringUTF( "ERR:unsupported image format" );

  std::lock_guard< std::mutex > lock( g_ocrMutex );
  const std::string key = dir + "|" + langs;
  if ( !g_api || g_apiKey != key ) {
    g_api.reset( new tesseract::TessBaseAPI() );
    // tessdata_fast packs are LSTM-only.
    if ( g_api->Init( dir.c_str(), langs.c_str(), tesseract::OEM_LSTM_ONLY ) != 0 ) {
      g_api.reset();
      g_apiKey.clear();
      return env->NewStringUTF( "ERR:could not load the OCR language packs" );
    }
    g_api->SetPageSegMode( tesseract::PSM_AUTO );
    // 0.0.13: Persian line-drop fix (tesseract-ocr/tesseract#4582). textord's
    // row-level noise rejection counts the dots of Arabic-script letters as
    // noise specks and silently drops whole Persian lines before the LSTM sees
    // them; textord_noise_rejrows=0 keeps them. Applied only when fas is loaded,
    // so eng/deu/ita/fra behave exactly as before.
    if ( ( "+" + langs + "+" ).find( "+fas+" ) != std::string::npos ) {
      g_api->SetVariable( "textord_noise_rejrows", "0" );
    }
    g_apiKey = key;
  }

  void * pixels = nullptr;
  if ( AndroidBitmap_lockPixels( env, bitmap, &pixels ) != ANDROID_BITMAP_RESULT_SUCCESS || !pixels )
    return env->NewStringUTF( "ERR:cannot read the image" );
  g_api->SetImage( static_cast< const unsigned char * >( pixels ), static_cast< int >( info.width ),
                   static_cast< int >( info.height ), 4, static_cast< int >( info.stride ) );
  const int rc = g_api->Recognize( nullptr );
  AndroidBitmap_unlockPixels( env, bitmap );
  if ( rc != 0 )
    return env->NewStringUTF( "ERR:recognition failed" );

  std::string out;
  std::unique_ptr< tesseract::ResultIterator > it( g_api->GetIterator() );
  if ( it ) {
    do {
      std::unique_ptr< char[] > word( it->GetUTF8Text( tesseract::RIL_WORD ) );
      if ( !word )
        continue;
      int l, t, r, b;
      if ( !it->BoundingBox( tesseract::RIL_WORD, &l, &t, &r, &b ) )
        continue;
      std::string w = word.get();
      sanitize( w );
      if ( w.find_first_not_of( ' ' ) == std::string::npos )
        continue;
      out += w + "\t" + std::to_string( l ) + "\t" + std::to_string( t ) + "\t" + std::to_string( r ) + "\t"
             + std::to_string( b ) + "\n";
    } while ( it->Next( tesseract::RIL_WORD ) );
  }
  g_api->Clear();
  return env->NewStringUTF( out.c_str() );
}
#endif
