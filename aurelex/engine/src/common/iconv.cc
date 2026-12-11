/* This file is (c) 2008-2012 Konstantin Isakov <ikm@goldendict.org>
 * Part of GoldenDict. Licensed under GPLv3 or later, see the LICENSE file */

#include "iconv.hh"
#include <vector>
#include <errno.h>
#include <string.h>
#include <QDebug>

Iconv::Iconv( const char * from ):
  state( iconv_open( Text::utf8, from ) )
{
  if ( state == (iconv_t)-1 ) {
    throw exCantInit( strerror( errno ) );
  }
}

Iconv::~Iconv()
{
  iconv_close( state );
}

QByteArray Iconv::fromUnicode( const QString & input, const char * toEncoding )
{
  // Convert QString to UTF-8
  QByteArray utf8Data = input.toUtf8();
  const char * inBuf  = utf8Data.constData();
  size_t inBytesLeft  = utf8Data.size();

  // Initialize iconv
  iconv_t cd = iconv_open( toEncoding, "UTF-8" );
  if ( cd == (iconv_t)-1 ) {
    qDebug() << "iconv_open failed";
    return {};
  }

  // Prepare output buffer
  size_t outBytesLeft = inBytesLeft * 4; // Allocate enough space
  std::vector< char > outBuf( outBytesLeft );
  char * outBufPtr = outBuf.data();

  // Perform conversion
  while ( inBytesLeft > 0 ) {
    size_t result = iconv( cd, const_cast< char ** >( &inBuf ), &inBytesLeft, &outBufPtr, &outBytesLeft );
    if ( result == (size_t)-1 ) {
      if ( errno == E2BIG ) {
        // Grow the buffer and retry
        size_t offset = outBufPtr - outBuf.data();
        outBuf.resize( outBuf.size() + inBytesLeft * 4 );
        outBufPtr = outBuf.data() + offset;
        outBytesLeft += inBytesLeft * 4;
      }
      else {
        iconv_close( cd );
        qDebug() << "iconv conversion failed";
        return {};
      }
    }
  }

  // Clean up
  iconv_close( cd );

  // Resize output buffer to actual size
  outBuf.resize( outBuf.size() - outBytesLeft );
  return QByteArray( outBuf.data(), outBuf.size() );
}

QString Iconv::convert( const void *& inBuf, size_t & inBytesLeft )
{
  size_t dsz = inBytesLeft;
  //avoid most realloc
  std::vector< char > outBuf( dsz + 32 );

  void * outBufPtr = &outBuf.front();

  // Conversion retry guard (fix-iconv-nonprogress-loop).
  //
  // The retry below grows the output buffer when iconv reports E2BIG. That
  // assumes a retry with more room makes progress, which is not guaranteed:
  // on Android's charset backend iconv can report E2BIG for an input and
  // return WITHOUT consuming a single byte, however much room it is given.
  // The loop then repeats with byte-identical state forever while the
  // allocation grows - observed as 517000 consecutive iterations with
  // inBytesLeft stuck at 1, which hangs the caller and eventually gets the
  // process killed with no crash record. glibc does not reach that state for
  // the same input, so the defect was invisible on the Windows host.
  //
  // Two independent guards, because either alone can be defeated:
  //
  //  1. Progress check. If an iteration leaves inBytesLeft unchanged, no
  //     amount of retrying can succeed, so stop. This does not depend on
  //     knowing which backend misbehaves, or on interpreting errno.
  //  2. Hard iteration bound, as a backstop against a variant of this bug
  //     that does consume a byte per pass. Far above real conversions, which
  //     finish in a handful of iterations; it exists to turn "hangs forever"
  //     into "fails visibly", not to tune performance.
  //
  // On either guard the conversion is abandoned and reported by the shorter
  // returned string, matching the function's existing "return what was
  // converted" contract - a caller cannot distinguish a guard trip from a
  // clean conversion, which is deliberate here: a dictionary whose text
  // cannot be converted should yield fewer/empty entries and let its index
  // build fail, rather than hang the scan for every other dictionary.
  const size_t kMaxConversionIterations = 4096;

  size_t outBufLeft    = outBuf.size();
  size_t result        = (size_t)( -1 );
  size_t iterations    = 0;
  while ( inBytesLeft > 0 ) {
    const size_t bytesBefore = inBytesLeft;
    result = iconv( state, (char **)&inBuf, &inBytesLeft, (char **)&outBufPtr, &outBufLeft );

    if ( ++iterations > kMaxConversionIterations ) {
      break;
    }

    if ( result == (size_t)-1 ) {
      if ( errno == E2BIG || outBufLeft == 0 ) {

        if ( inBytesLeft > 0 ) {
          // No progress => this input cannot be converted by retrying. Stop
          // rather than grow the buffer and repeat identical work forever.
          if ( inBytesLeft == bytesBefore ) {
            break;
          }

          // Grow the buffer and retry
          // The pointer may get invalidated so we save the diff and restore it
          size_t offset = (char *)outBufPtr - &outBuf.front();
          outBuf.resize( outBuf.size() + dsz );
          outBufPtr = &outBuf.front() + offset;
          outBufLeft += dsz;
          continue;
        }
      }
      break;
    }
  }

  // No shift-state flush: the conversion target is always UTF-8 (see the Iconv
  // constructor), which is stateless, so there is nothing to flush. The POSIX
  // reset call iconv(state, NULL, NULL, ...) segfaults on some Android Bionic
  // versions (observed SIGSEGV fault addr 0x0 in iconv+40 on Android 10), so it
  // must not be issued here even though glibc tolerates it.

  size_t datasize = outBuf.size() - outBufLeft;
  //  QByteArray ba( &outBuf.front(), datasize );
  return QString::fromUtf8( &outBuf.front(), datasize );
}

std::u32string Iconv::toWstring( const char * fromEncoding, const void * fromData, size_t dataSize )
{
  /// Special-case the dataSize == 0 to avoid any kind of iconv-specific
  /// behaviour in that regard.

  if ( dataSize == 0 ) {
    return {};
  }

  Iconv ic( fromEncoding );

  QString outStr = ic.convert( fromData, dataSize );
  return outStr.toStdU32String();
}

std::string Iconv::toUtf8( const char * fromEncoding, const void * fromData, size_t dataSize )

{
  // Similar to toWstring

  if ( dataSize == 0 ) {
    return {};
  }

  Iconv ic( fromEncoding );

  const QString outStr = ic.convert( fromData, dataSize );
  return outStr.toStdString();
}

std::string Iconv::toUtf8( const char * fromEncoding, std::u32string_view str )
{
  // u32string::size -> returns the number of char32_t instead of the length of bytes
  return toUtf8( fromEncoding, str.data(), str.size() * sizeof( char32_t ) );
}

QString Iconv::toQString( const char * fromEncoding, const void * fromData, size_t dataSize )
{
  if ( dataSize == 0 ) {
    return {};
  }

  Iconv ic( fromEncoding );
  return ic.convert( fromData, dataSize );
}
QString Iconv::findValidEncoding( const QStringList & encodings )
{
  for ( const QString & encoding : encodings ) {
    iconv_t cd = iconv_open( "UTF-8", encoding.toUtf8().constData() );
    if ( cd != (iconv_t)-1 ) {
      iconv_close( cd );
      return encoding;
    }
  }
  return {};
}
