# Curated channel categories

IPTV-org's own categories are uneven: in December 2026, 2,729 of the 11,423 channels in `index.m3u` were only
"General" and 1,534 had none. TellyBari ships a curated set of 16 categories (news, sports, movies, series,
entertainment, kids, music, religious, documentary, education, lifestyle, business, shop, legislative, weather,
general), shown only when Settings › Channels › "Channel categories" is on (off by default, DECISIONS D42).

How `core/data/src/main/assets/channel_categories.tsv` was made (2026-12-07):

1. Dump the channel list exactly as the app assembles it (same keys): run the app's `M3uParser` + `PlaylistAssembler`
   over `https://iptv-org.github.io/iptv/index.m3u` and write `key, name, country, iptv_categories` as TSV
   (a throwaway JVM test in `:core:parsing`; not kept in the repo).
2. Split it into 16 chunks of ~714 rows and give each chunk to one Claude Haiku agent with the instructions in
   [`agent-prompt.md`](agent-prompt.md). Each agent judged every row itself (name, country, the playlist's hint and
   well-known brands) and wrote `key, categories, confidence`.
3. Validate and merge with [`merge.py`](merge.py): all keys present once, only allowed ids, at most two per channel; a
   `low` confidence answer never replaces a specific playlist category. Only channels whose result differs from
   `CategoryTaxonomy.fold(playlist categories)` are written (1,470 rows, ~39 KB).

Result (11,423 channels): 6,447 agreed with IPTV-org's specific category, 695 were changed (sample review: mostly
corrections such as MTV Rocks → music, "Black Family Sitcoms" → series), 565 "General"/empty channels got a specific
category, and 3,885 stay "general" (general broadcasters and channels whose name gives no clear evidence).
The categories are an informed best effort, not data from the broadcasters; channels added to IPTV-org later use
the folded playlist categories until the file is regenerated.
