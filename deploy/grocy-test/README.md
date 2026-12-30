# A Grocy to test the import with

English | [Deutsch](README.de.md)

A throw-away installation of [Grocy](https://grocy.info) with a made-up household. The import from Grocy (FM-IMP) is
built and tested against what its API answers; no real Grocy is needed for that. It is no part of GrocMan and nothing
for a household of its own: its credentials are known to everybody, and all data is gone when it stops.

You need Docker with Compose and `curl`; the script runs on Linux and in Git Bash on Windows, from any folder.

```sh
sh deploy/grocy-test/grocy.sh up       # starts Grocy, waits until it answers
sh deploy/grocy-test/grocy.sh seed     # fills it: products, stock and a journal of every booking type
sh deploy/grocy-test/grocy.sh record   # writes its answers to backend/src/test/resources/importing/grocy
sh deploy/grocy-test/grocy.sh compare  # records anew into a folder of its own here and compares with the recordings there
sh deploy/grocy-test/grocy.sh down     # removes everything, data included
```

- Address: http://127.0.0.1:18177, on this machine only. Sign in as `admin` / `admin`. The key of the API is set in
  `grocy.sh`; Grocy makes further ones under "Manage API keys".
- Grocy has no way to the internet: its network is `internal`, and only the gateway beside it publishes the port.
- Project `grocman-grocy`, containers `grocman-grocy` and `grocman-grocy-gateway`: it runs beside the other stacks.

## Recordings

`index.tsv` lists every request with the status, the content type and the file of its answer. The files are what Grocy
sent, byte for byte, with one exception: `os` in `system-info.json` names the kernel of the machine that records, and
`record` writes `Linux` in its place. Two recordings of fresh instances differ in what Grocy makes anew: points in time,
dates reckoned from the day of the run, and the ids of stock entries and bookings (`stock_id`, `transaction_id`,
`correlation_id`). `compare` replaces these (`normalise.php`) and reports every other difference.

After a change of `seed.php`: `down`, `up`, `seed`, `record`. Append to the seed, do not insert: the order of the
requests decides the numbers of the records. What the answers mean is in `Planung/Recherche/Grocy-API.md` (German).
