#!/usr/bin/env python3
"""Merge the per-chunk categorisation results into the app's override asset.

Usage: merge.py <work-dir>
  <work-dir>/channels.tsv          key, name, country, iptv_categories  (dump of the app's own playlist assembly)
  <work-dir>/out/chunk_NN.out.tsv  key, categories, confidence          (one file per agent, same key order)
Writes core/data/src/main/assets/channel_categories.tsv: only channels whose curated categories differ from
fold(iptv_categories). The fold rules here must match core/parsing CategoryTaxonomy.fold.
"""
import collections, csv, glob, os, sys

ALLOWED = ["news", "sports", "movies", "series", "entertainment", "kids", "music", "religious", "documentary",
           "education", "lifestyle", "business", "shop", "legislative", "weather", "general"]
FOLD = {"animation": "kids", "comedy": "entertainment", "cooking": "lifestyle", "travel": "lifestyle",
        "outdoor": "lifestyle", "auto": "lifestyle", "relax": "lifestyle", "science": "documentary",
        "classic": "movies", "culture": "entertainment", "family": "entertainment", "public": "general",
        "interactive": "entertainment"}


def fold(hints):
    out = []
    for h in hints:
        h = FOLD.get(h, h)
        if h in ALLOWED and h not in out:
            out.append(h)
    specific = [h for h in out if h != "general"]
    return (specific or ["general"])[:2]


def main(work):
    channels = {r["key"]: r for r in csv.DictReader(open(os.path.join(work, "channels.tsv"), encoding="utf-8"), delimiter="\t")}
    seen, overrides, stats = set(), {}, collections.Counter()
    for path in sorted(glob.glob(os.path.join(work, "out", "chunk_*.out.tsv"))):
        for line in list(open(path, encoding="utf-8"))[1:]:
            key, cats, confidence = line.rstrip("\n").split("\t")
            cats = cats.split(";")
            assert key in channels and key not in seen, key
            assert 1 <= len(cats) <= 2 and all(c in ALLOWED for c in cats), line
            seen.add(key)
            folded = fold([h for h in channels[key]["iptv_categories"].split(";") if h])
            # An unsure answer never overrides a specific category from the playlist itself.
            if confidence == "low" and folded != ["general"]:
                cats = folded
                stats["low kept playlist category"] += 1
            if cats != folded:
                overrides[key] = cats
    missing = set(channels) - seen
    assert not missing, f"{len(missing)} channels without a result"
    out = os.path.join(os.path.dirname(__file__), "..", "..", "core", "data", "src", "main", "assets", "channel_categories.tsv")
    with open(out, "w", encoding="utf-8") as f:
        f.write("# TellyBari curated categories for IPTV-org channels: key<TAB>categories. Only channels whose curated\n")
        f.write("# categories differ from the folded IPTV-org categories (core/parsing CategoryTaxonomy.fold) are listed.\n")
        for key in sorted(overrides):
            f.write(key + "\t" + ";".join(overrides[key]) + "\n")
    print(f"{len(seen)} channels, {len(overrides)} overrides, {dict(stats)} -> {os.path.normpath(out)}")


if __name__ == "__main__":
    main(sys.argv[1])
