# Charity embeddings (experimental pie generator)

The pie generator finds charities whose description is closest to what a user writes. Each charity's
description is embedded **once, here, outside the app**, and the vectors are loaded into the
`charity_embeddings` table (`V21__charity_embeddings.sql`). At request time the app embeds only the user's
paragraph (`VoyageClient`).

## 1. Embed

```bash
cd scripts/embeddings
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
export VOYAGE_API_KEY=...            # dashboard.voyageai.com
.venv/bin/python embed_charities.py --dry-run          # counts, token estimate, sample texts
.venv/bin/python embed_charities.py --limit 50         # trial run
.venv/bin/python embed_charities.py                    # the rest (resumes from charity_embeddings.csv)
```

* Uses `voyage-4-lite`, 512 dimensions, on the standard endpoint: it comes out of the account's free tokens
  (the Batch API gets none).
* Only registered main charities with an activities text and latest income ≥ `--min-income` (default £500k)
  are embedded. Lower it for wider coverage, at the cost of tokens and time.
* Without a payment method on the Voyage account the rate limits are very low; the script waits and retries,
  but a full run can then take many hours. Adding a card lifts the limits and the free tokens still apply.
* The CSV also keeps each charity's activities text and tags, which the editor shows under a suggested pie.
  A CSV made before those columns existed can be upgraded without re-embedding:
  `.venv/bin/python embed_charities.py --add-details`.
* The text is `"{Name}. {activities}. Causes: … Helps: …"`, from the Commission's public register extract
  (downloaded to `extract/`).

## 2. Import

Into any database that has run the migrations (dev, or Render via its external connection string).
The table is keyed on registered charity number, so the same file loads into every environment.

```bash
psql "$DATABASE_URL" -c 'TRUNCATE charity_embeddings'
psql "$DATABASE_URL" -c "\copy charity_embeddings (charity_number, model, embedding, activities, tags) FROM 'charity_embeddings.csv' CSV HEADER"
```

Check it:

```bash
psql "$DATABASE_URL" -c "SELECT c.name FROM charity_embeddings e JOIN charities c USING (charity_number) ORDER BY e.embedding <=> (SELECT embedding FROM charity_embeddings WHERE charity_number = 219099) LIMIT 5"
```

(219099 is the RSPCA: expect other animal charities.)

## 3. Turn it on

Set `VOYAGE_API_KEY` and `PIE_GENERATOR_ENABLED=true` in the app's environment.
