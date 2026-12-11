// Dictionary Client 0.0.7: full-text search is not part of the app (headword
// lookup only), so the Xapian-backed FtsHelpers is replaced by this stub and
// Xapian is no longer linked. Same interface as engine/src/ftshelpers.cc.
#include "ftshelpers.hh"

namespace FtsHelpers {

bool ftsIndexIsOldOrBad( BtreeIndexing::BtreeDictionary * )
{
  return false; // never ask for a (re)build
}

void setYieldCallback( std::function< void() > ) {}

void makeFTSIndex( BtreeIndexing::BtreeDictionary *, QAtomicInt & ) {}

void FTSResultsRequest::run()
{
  finish();
}

} // namespace FtsHelpers
