#!/usr/bin/env python3
"""Embed registered charities with Voyage for the experimental pie generator.

Run by hand, outside the app (see README.md). Reads the Charity Commission's public register extract, builds one
text per charity (name, the trustees' activities text, What/Who classifications) and embeds it with the standard
Voyage embeddings endpoint (not the Batch API, which gets no free tokens). Writes a CSV that psql \\copy loads into
the charity_embeddings table (db/migration/V21__charity_embeddings.sql), with each charity's activities text and
tags for the preview shown under a suggested pie (V22__charity_embedding_details.sql).

The output file is also the checkpoint: run the same command again after a crash and it carries on where it stopped.
"""

import argparse
import csv
import io
import json
import os
import sys
import time
import urllib.request
import zipfile
from pathlib import Path

import voyageai

EXTRACT_BASE = "https://ccewuksprdoneregsadata1.blob.core.windows.net/data/json"
CHARITY_ZIP = "publicextract.charity.zip"
CLASSIFICATION_ZIP = "publicextract.charity_classification.zip"

MODEL = "voyage-4-lite"
DIMENSIONS = 512  # must match halfvec(512) in V21__charity_embeddings.sql and VoyageClient
MAX_ACTIVITIES_CHARS = 2000

# Short names from model/CharityCategory.java and model/CharityBeneficiary.java. GENERAL/OTHER and 205-207 say
# nothing about what a charity does or who it helps, so they're left out of the text.
WHAT = {
    "102": "Education", "103": "Health", "104": "Disability", "105": "Poverty", "106": "Overseas aid",
    "107": "Housing", "108": "Faith", "109": "Arts and culture", "110": "Sport", "111": "Animals",
    "112": "Environment", "113": "Community", "114": "Forces and veterans", "115": "Human rights",
    "116": "Leisure",
}
WHO = {"201": "Children and young people", "202": "Older people", "203": "Disabled people",
       "204": "Ethnic groups"}


def download(name: str, data_dir: Path) -> Path:
    path = data_dir / name
    if not path.exists():
        print(f"Downloading {name} ...", file=sys.stderr)
        urllib.request.urlretrieve(f"{EXTRACT_BASE}/{name}", path)
    return path


def read_extract(zip_path: Path) -> list[dict]:
    """Each zip holds one JSON array (UTF-8 with a BOM)."""
    with zipfile.ZipFile(zip_path) as z:
        member = next(n for n in z.namelist() if n.endswith(".json"))
        with z.open(member) as f:
            return json.load(io.TextIOWrapper(f, encoding="utf-8-sig"))


def is_registered_main(row: dict) -> bool:
    """The same rule as RegisterExtractImporter."""
    return (row.get("registered_charity_number") is not None
            and row.get("linked_charity_number") == 0
            and (row.get("charity_registration_status") or "").lower() == "registered"
            and (row.get("charity_name") or "").strip() != "")


def display_name(name: str) -> str:
    """Register names are in block capitals; title case reads better to the model."""
    return name.strip().title() if name.isupper() else name.strip()


HEADER = ["charity_number", "model", "embedding", "activities", "tags"]


def build_texts(data_dir: Path, min_income: int) -> dict[int, tuple[str, str, str]]:
    """Registered number -> (text to embed, activities, tags)."""
    charities = read_extract(download(CHARITY_ZIP, data_dir))
    if charities and "charity_activities" not in charities[0]:
        sys.exit("The charity extract has no charity_activities field any more: check the extract's columns.")

    kept = {}
    for row in charities:
        activities = (row.get("charity_activities") or "").strip()
        income = row.get("latest_income") or 0
        if is_registered_main(row) and activities and income >= min_income:
            kept[int(row["registered_charity_number"])] = (row["charity_name"], activities[:MAX_ACTIVITIES_CHARS])
    del charities

    what: dict[int, list[str]] = {}
    who: dict[int, list[str]] = {}
    for row in read_extract(download(CLASSIFICATION_ZIP, data_dir)):
        number = row.get("registered_charity_number")
        if number not in kept or row.get("linked_charity_number") != 0:
            continue
        code = str(row.get("classification_code"))
        kind = (row.get("classification_type") or "").lower()
        if kind == "what" and code in WHAT:
            what.setdefault(number, []).append(WHAT[code])
        elif kind == "who" and code in WHO:
            who.setdefault(number, []).append(WHO[code])

    texts = {}
    for number, (name, activities) in kept.items():
        causes, helps = sorted(what.get(number, [])), sorted(who.get(number, []))
        text = f"{display_name(name)}. {activities.rstrip('.')}."
        if causes:
            text += f" Causes: {', '.join(causes)}."
        if helps:
            text += f" Helps: {', '.join(helps)}."
        texts[number] = (text, activities, ", ".join(causes + helps))
    return texts


def already_done(out: Path) -> set[int]:
    if not out.exists():
        return set()
    with out.open(newline="") as f:
        reader = csv.DictReader(f)
        if reader.fieldnames != HEADER:
            sys.exit(f"{out} is from an older version of this script: run it once with --add-details first.")
        return {int(row["charity_number"]) for row in reader}


def add_details(out: Path, texts: dict[int, tuple[str, str, str]]) -> None:
    """Rewrites an older CSV (no activities/tags columns) with them added, keeping its vectors: no tokens spent."""
    tmp = out.with_suffix(".tmp")
    missing = 0
    with out.open(newline="") as src, tmp.open("w", newline="") as dst:
        writer = csv.writer(dst)
        writer.writerow(HEADER)
        for row in csv.DictReader(src):
            _, activities, tags = texts.get(int(row["charity_number"]), ("", "", ""))
            missing += not activities
            writer.writerow([row["charity_number"], row["model"], row["embedding"], activities, tags])
    tmp.replace(out)
    print(f"Added details to {out} ({missing} charities no longer in the extract were left without)", file=sys.stderr)


def embed_with_backoff(client: voyageai.Client, texts: list[str]) -> list[list[float]]:
    delay = 20
    while True:
        try:
            return client.embed(texts, model=MODEL, input_type="document",
                                output_dimension=DIMENSIONS).embeddings
        except (voyageai.error.RateLimitError, voyageai.error.ServiceUnavailableError,
                voyageai.error.Timeout, voyageai.error.APIConnectionError) as e:
            print(f"  {type(e).__name__}; waiting {delay}s", file=sys.stderr)
            time.sleep(delay)
            delay = min(delay * 2, 300)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", type=Path, default=Path("charity_embeddings.csv"))
    parser.add_argument("--data-dir", type=Path, default=Path("extract"),
                        help="where the downloaded extract zips are kept (re-used between runs)")
    parser.add_argument("--min-income", type=int, default=500_000, help="latest income in pounds (default 500000)")
    parser.add_argument("--limit", type=int, help="embed at most this many charities (for a trial run)")
    parser.add_argument("--batch-size", type=int, default=128)
    parser.add_argument("--dry-run", action="store_true", help="print a few texts and a token estimate; embed nothing")
    parser.add_argument("--add-details", action="store_true",
                        help="add the activities and tags columns to a CSV made before they existed; embed nothing")
    args = parser.parse_args()

    args.data_dir.mkdir(parents=True, exist_ok=True)
    texts = build_texts(args.data_dir, args.min_income)
    if args.add_details:
        add_details(args.out, texts)
        return
    done = already_done(args.out)
    todo = [(n, t) for n, t in sorted(texts.items()) if n not in done]
    if args.limit is not None:
        todo = todo[:args.limit]

    approx_tokens = sum(len(t[0]) for _, t in todo) // 4
    print(f"{len(texts)} charities match; {len(done)} already embedded; {len(todo)} to do "
          f"(~{approx_tokens:,} tokens)", file=sys.stderr)
    if args.dry_run:
        for number, (text, _, _) in todo[:5]:
            print(f"\n{number}: {text}")
        return
    if not todo:
        return

    client = voyageai.Client(api_key=os.environ["VOYAGE_API_KEY"], max_retries=0)
    new_file = not args.out.exists()
    with args.out.open("a", newline="") as f:
        writer = csv.writer(f)
        if new_file:
            writer.writerow(HEADER)
        for start in range(0, len(todo), args.batch_size):
            batch = todo[start:start + args.batch_size]
            vectors = embed_with_backoff(client, [text for _, (text, _, _) in batch])
            for (number, (_, activities, tags)), vector in zip(batch, vectors):
                writer.writerow([number, MODEL, "[" + ",".join(f"{x:.4f}" for x in vector) + "]", activities, tags])
            f.flush()
            print(f"  {min(start + args.batch_size, len(todo))}/{len(todo)}", file=sys.stderr)


if __name__ == "__main__":
    main()
