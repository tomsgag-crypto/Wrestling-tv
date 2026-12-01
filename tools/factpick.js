// shared fact picker (also pasted into app.js)
function factsFrom(txt) {
  var keep = /^(Production|Development|Writing|Pre-production|Casting|Filming|Principal photography|Post-production|Visual effects|Special effects|Design|Costumes|Music|Soundtrack|Stunts|Makeup|Creature design|Animation|Trivia|Cameos|Easter eggs|Themes|Inspiration|Background)\b/i;
  var parts = txt.split(/\n(==+)\s*([^=\n]+?)\s*\1\n/), body = '';
  for (var i = 1; i + 2 < parts.length + 1; i += 3) { if (keep.test(parts[i + 1] || '')) body += '\n' + (parts[i + 2] || ''); }
  var sents = body.split(/(?<=[.!?])\s+(?=[A-Z])/).map(function (x) { return x.replace(/\s+/g, ' ').trim(); })
    .filter(function (x) { return x.length > 50 && x.length < 240 && !/^(it|this|these|that|they|he|she|his|her|its|however|also|in addition|additionally)\b/i.test(x) && !/[\[“"]|\(born|ISBN|:$/.test(x); });
  var POS = /improvis|ad-?lib|accident|injur|broke (his|her|a|their)|real (blood|gun|snake|spider|tears|bullet|fire|explosion|vomit)|actually|turned down|originally (cast|wanted|intended|written|planned|envisioned|conceived)|first choice|auditioned|cameo|easter egg|hidden|secretly|nickname|did (his|her|their) own|own stunts|in (one|a single) take|refused|insisted|gained \d+|lost \d+|pounds|kilograms|shaved|dog|cat\b|snake|horse|shark|spider|rat\b|record|youngest|oldest|longest|largest|biggest|only (film|time|actor|person)|childhood|homage|tribute|named after|freezing|desert|banned|terrified|scared|laugh|prank|joke|ate |eating|vomit|drunk|real[- ]life|fan of|favourite|favorite|without (telling|knowing)|surprise|unaware|kept .* secret|played by .* (son|daughter|wife|husband|brother|sister|father|mother)|voiced|reportedly|rumou?r|nearly|almost|replaced|fired|quit|walked off|edited out|cut from|deleted|alternate ending|original ending|test screening|reshot|reshoots|ketchup|chocolate|syrup|puppet|animatronic|practical|miniature|cgi|lego|guinness/gi;
  var NEG = /budget|financ|distribut|\brights\b|\bdeal\b|contract|executive|treatment|box office|gross|revenue|signed on to|production compan|announced|in talks|negotiat|release date|principal photography (began|commenced|started|wrapped)|filming (began|commenced|started|wrapped)|was hired|were hired|was set to|tax|investor|greenlit|green-lit|pitch|option(ed)? the|screenplay (was|by)|draft|credited|credit/gi;
  var scored = sents.map(function (x) { var p = (x.match(POS) || []).length, n = (x.match(NEG) || []).length; return { x: x, s: p * 3 - n * 4 + (/\d/.test(x) ? 1 : 0) }; })
    .filter(function (o) { return o.s >= 3; }).sort(function (a, b) { return b.s - a.s; });
  return scored.slice(0, 8).map(function (o) { return o.x; });
}
if (typeof module !== 'undefined') module.exports = factsFrom;
