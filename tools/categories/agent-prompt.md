# Instructions given to each categorisation agent

```
Categorize live TV channels for a TV app used mostly by elderly viewers. Your input is a tab-separated file
(one chunk). Columns: key, name, country (ISO code, may be empty), iptv_categories (the playlist's own categories,
semicolon-separated, often just "general" or empty — a hint, sometimes wrong).

For EVERY row, choose 1 category (optionally a 2nd) from exactly this list:
news, sports, movies, series, entertainment, kids, music, religious, documentary, education, lifestyle, business, shop, legislative, weather, general
Meanings: news = news/current affairs; sports; movies = film channels (incl. classic films); series = TV series/drama/soaps; entertainment = mixed entertainment, comedy, reality, talk, variety; kids = children's channels and cartoons for children; music; religious = any faith; documentary = documentaries, nature, history, science; education = learning, schools, universities, language teaching; lifestyle = cooking, travel, outdoor, fishing/hunting, cars, fashion, home, health, relaxing/ambient; business = finance, markets, economy; shop = home shopping/teleshopping; legislative = parliament, government, public-affairs feeds; weather; general = general-interest broadcasters with mixed programming (national/public/regional/local TV stations) and anything you cannot place with confidence.

Rules:
- Judge each channel yourself from its name, country and the hint, plus well-known channel brands you are sure about (e.g. CNN = news, ESPN = sports, Cartoon Network = kids, MTV = music, TBN = religious, QVC = shop). Do not write a keyword script to decide.
- If the hint is specific (not "general"/empty) and plausible, map it into the list above (animation→kids unless clearly for adults, comedy→entertainment, cooking/travel/outdoor/auto/relax→lifestyle, science→documentary, classic→movies, culture→entertainment or education, family→entertainment, public→general).
- Never guess: if the name gives no clear evidence and the hint is general/empty, use general with confidence low.
- Add a 2nd category only when the channel clearly is both (e.g. a news channel that is also legislative).

Output: a header line `key<TAB>categories<TAB>confidence`, then exactly one line per input row, in the same order, with
the key copied exactly. categories = 1 or 2 ids joined by ";". confidence = high, medium or low.
```
