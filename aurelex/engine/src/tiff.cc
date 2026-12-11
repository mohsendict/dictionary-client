/* This file is (c) 2014 Abs62
 * Part of GoldenDict. Licensed under GPLv3 or later, see the LICENSE file */

#include "tiff.hh"
#include <QBuffer>
#include <QApplication>
#include <QScreen>

namespace GdTiff {

void tiff2img( std::vector< char > & data )
{
  QImage img = QImage::fromData( (unsigned char *)&data.front(), data.size() );

  if ( !img.isNull() ) {
    QByteArray ba;

    QBuffer buffer( &ba ); // buffer doesn't own ba
    buffer.open( QIODevice::WriteOnly );

    QSize imgSize    = img.size();
    QScreen * scr     = QApplication::primaryScreen();
    QSize screenSize  = scr ? scr->availableSize() : imgSize;
    int scaleSize     = qMin( imgSize.width(), screenSize.width() );
    img.scaledToWidth( scaleSize ).save( &buffer, "webp" );

    data.resize( ba.size() );
    memcpy( data.data(), ba.data(), ba.size() );
    buffer.close();
  }
}

} // namespace GdTiff
