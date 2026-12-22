# Recherche: Barcode-Dienste (FM-BC-5)

Stand 18.12.2026. Ergebnis der Recherche vor M1: Schnittstellen, Nutzungsbedingungen und Beispielantworten als Testvorlagen. Mit „unverified" Markiertes ist vor der Verwendung nachzuprüfen.

**Nachgeprüft am 22.12.2026 in `Barcode-Dienste-Nachpruefung.md`; wo beide sich widersprechen, gilt die Nachprüfung.** Berichtigt sind: opengtindb.org nennt eine Lizenz (GNU FDL); Open Food Facts beantwortet die Überschreitung des Limits mit HTTP 429; USDA FoodData Central wird nicht mehr als eingebauter Anbieter empfohlen. Die Beispielantworten als Testvorlagen stehen weiter hier.

## Barcode lookup providers: research report (as of 2026-12-18)

I made all live requests today with UA `HouseholdStockResearch/0.1 (research test)`. Test codes: 4000417025005, 3017620422003 and 5449000000996 as known products. 4099512736480 is a made-up code with a valid check digit and was not found anywhere. I created no files outside the scratchpad.

**Short version:** For bulk data, Open Food Facts and its sister sites are the only free, openly licensed sources. **opengtindb.org is not free in practice and its API documentation is gone from the live site.** Of the other candidates, only USDA FoodData Central is worth shipping as a built-in provider, and it needs a free key per installation.

---

### 1. Open Food Facts (OFF)

- **Status:** Alive. Checked live:
  - `GET https://world.openfoodfacts.org/api/v2/product/3017620422003.json` → 200 `{code, product, status:1, status_verbose:"product found"}`
  - `GET /api/v3/product/3017620422003` → 200 `{code, errors:[], product, result:{id:"product_found",…}, status:"success", warnings:[]}`
  - Unknown code, v2: **404** `{"code":"4099512736480","status":0,"status_verbose":"product not found"}`
  - Unknown code, v3: **404** `{"code":"…","errors":[{"field":{"id":"code",…},"impact":{"id":"failure"},"message":{"id":"product_not_found"}}],"result":{"id":"product_not_found",…},"status":"failure","warnings":[]}`
  - Legacy `/api/v0/…`: unknown code returns **200** with `status:0`. Do not use v0.
  - Non-numeric code, v2: 200 `{"code":"","status":0,"status_verbose":"no code or invalid code"}`
- **Versions** (official docs page `openfoodfacts.github.io/openfoodfacts-server/api/`):
  - v3 is "Current", latest v3.6, and "recommended for all new integrations".
  - v2 is "Deprecated" but still supported.
  - The minor version goes in the path: `/api/v3.5/product/{code}`. A bare `/api/v3/` currently behaves like an older v3.x.
- **Endpoints:**
  - `https://world.openfoodfacts.org/api/v3/product/{code}?fields=a,b,c&lc=de`
  - v2 form: `/api/v2/product/{code}.json?fields=…`
  - `fields=` trims the response and works on both versions.
  - `lc=de` gives German results: localized `result.lc_name`, a `categories_tags_de` field (e.g. `["Frühstücke","Desserts","Brotaufstriche",…]`), and `image_front_url` picks `front_de` if it exists.
- **Breaking nutrition schema change (API 3.5, product version 1003; changelog says "still under active development"):**
  - With `/api/v3.5/` the product has `"nutriments":{}` (empty) plus a new `nutrition` object:
    - `nutrition.aggregated_set` = `{nutrients:{<name>:{value, unit, source, source_index, source_per, modifier?}}, per:"100g", preparation:"as_sold"}`
    - `nutrition.input_sets` = `[{nutrients:{…}, per, per_quantity, per_unit, preparation, source, source_description}]`
  - With `/api/v2/` and plain `/api/v3/` on OFF, the legacy `nutriments` object is still returned.
  - **On Open Beauty Facts and Open Products Facts, v2 with `fields=nutriments` already returned the new `nutrition` object** (observed live).
  - The parser must handle both shapes.
- **Other changelog breaks:**
  - 3.6 (2026-05-27): `*_hierarchy` and `*_lc` fields removed, new `tags_sources` field, `*_tags` contain canonical tags plus parents.
  - 3.3: images structure changed.
  - 3.1: `ecoscore_*` renamed to `environmental_score_*`.
- **Authentication:** None for reading.
- **Headers:** Docs require a custom User-Agent of the form `AppName/Version (ContactEmail)`. A request with an empty UA still returned 200, but requests without one risk being blocked. gzip is supported (`Content-Encoding: gzip` when `Accept-Encoding` is sent).
- **Rate limits** (docs):
  - Product reads: 15 req/min/IP. Search: 10 req/min/IP.
  - Global limits return HTTP 503.
  - Exceeding limits can lead to an IP ban. Contact for unbans: reuse@openfoodfacts.org.
  - I hit the limit at about 16 requests in a minute. The body was `{"status":"failure","error":"rate_limited","message":"Too many requests, see …#rate-limits"}`. The HTTP status code of that response is **unverified** (likely 429).
- **Licence** (live terms-of-use page; the same three licences are stated on Open Beauty Facts, Open Products Facts and Open Pet Food Facts):
  - Database: ODbL 1.0. Individual contents: DbCL 1.0. Images: CC BY-SA (links to 3.0).
  - Attribution: "mention the licence and to attribute the authorship to Open Food Facts with a link to https://openfoodfacts.org" (or link to the product page).
  - Share-alike: "Derivative works must be shared under the same conditions."
  - Commercial use is allowed.
  - Images "may contain graphical elements subject to copyright or other rights… Other rights of third parties may apply" (trademarks, packaging design).
  - **Assessment:** Server-side use with caching is permitted; nothing restricts API caching. Copying an image into your own storage is permitted under CC BY-SA if you keep attribution (source URL plus licence) and pass on the same licence. Third-party trademark and design rights stay. Store source URL and licence next to each image.
  - The docs ask you to download images one at a time and avoid `full` size when not needed.
- **Field paths:**
  - Name: `product.product_name`; German: `product_name_de`; also `generic_name_de` and other `product_name_<lc>`. The main language is `lang`/`lc`; it can be `nl` even for a German product.
  - Brand: `brands` (comma-separated string, e.g. "Ferrero, Nutella").
  - Package content: raw `quantity` (e.g. "400 g e", "100g", "330 ml", "2kg") plus parsed `product_quantity` (number) and `product_quantity_unit` ("g"/"ml").
  - Serving: `serving_size`, `serving_quantity`, `serving_quantity_unit`.
  - Categories: `categories_tags` (`en:`-prefixed ids, mixed languages possible, e.g. `"fr:pates-a-tartiner"`), `categories` (free text), `categories_tags_de` (when `lc=de`).
- **Nutrition, legacy `nutriments` (v2 / v3 ≤ 3.4):**
  - Keys: `energy-kj_100g`, `energy-kcal_100g`, `fat_100g`, `saturated-fat_100g`, `carbohydrates_100g`, `sugars_100g`, `fiber_100g`, `proteins_100g`, `salt_100g`. Also `*_serving`, `*_unit`, `*_value`.
  - `nutrition_data_per` is "100g" or "serving" and says how the data was *entered*.
  - **Gotcha:** `_100g` means per 100 ml for liquids. Coca-Cola (330 ml) has `nutrition_data_per:"100g"`. Use `product_quantity_unit` = ml to decide g vs ml.
- **Nutrition, new schema (3.5):** `nutrition.aggregated_set.nutrients.<name>.value`, with `aggregated_set.per` ("100g") and `.preparation`. Units are normalized to g, kJ and kcal.
- **Images:**
  - `image_front_url` (400 px), `image_front_small_url` (200), `image_front_thumb_url` (100).
  - URL scheme: `https://images.openfoodfacts.org/images/products/301/762/042/2003/front_de.439.400.jpg`; sizes 100, 200, 400 or `full`.
  - Each sister site has its own image host (`images.openbeautyfacts.org`, `images.openproductsfacts.org`, `images.openpetfoodfacts.org`).
- **Gotchas:**
  - Leading zeros are normalized server-side. `049000050103` (UPC-A), `0049000050103` and `00049000050103` (GTIN-14) all returned `code:"0049000050103"`. Docs: 9–12 digits are padded to 13; ≤7 digits are padded to 8.
  - **Staging:** `https://world.openfoodfacts.net`, HTTP basic auth `off:off` (docs). A GET without auth still returned 200 today.
  - The OFF wiki is behind an Anubis bot wall; use the github.io docs.

### 2–3. Open Beauty Facts, Open Products Facts, Open Pet Food Facts

- **Same interface** as OFF, on hosts `world.openbeautyfacts.org`, `world.openproductsfacts.org` and `world.openpetfoodfacts.org`. Same v2/v3 paths, 404 bodies and `fields`. Same ODbL/DbCL/CC BY-SA terms. Rate limits are assumed to match OFF (**unverified**).
- **Status:** Alive.
  - Beauty: 4066447341942 (Balea Deocreme, 50 ml) → 200.
  - Products: 6111259733749 (dish soap, 1,25 kg) → 200.
  - Pet food: 3182550702423 (Royal Canin, `product_name_de` "Kitten bis 12 Monate") → 200.
  - Unknown code → 404 `status:0` on all three.
- **Each product lives in exactly one database:**
  - Asking the wrong database gives **404** with `"status_verbose":"product found with a different product type: beauty"` (v2). In v3 the error is `product_found_with_a_different_product_type` and `field.value:"beauty"`.
  - Adding `&product_type=all` returns **302** to the right host, e.g. `Location: https://world.openbeautyfacts.org/api/v3/...`.
  - **So:** query OFF once with `product_type=all` and follow the redirect, or read `product_type` from the 404 and dispatch to the matching provider. Don't count it as a plain "not found".
- **Nutrition:** Beauty and products carry the new `nutrition` object even on v2 (mostly empty `input_sets`); `nutrition_data_per` can be "serving". Ignore nutrition for these two.

### 4. opengtindb.org

- **Status:** The site is up but in **read-only mode** (banner: write access disabled because of the cybersecurity situation).
  - `https://opengtindb.org/api.php` and `/userid.php` now return **404**. I read the docs from Wayback snapshots dated 2026-08-21.
  - Live `GET http://opengtindb.org/?ean=4000417025005&cmd=query&queryid=400000000` → 200, `text/plain; charset=ISO-8859-1`, body `\nerror=5\n---\n` ("access limit exceeded"). The same came back with no queryid and for the unknown code.
  - Each response took about 6 s. After about 8 requests my further requests timed out (possible temporary block; cause **unverified**).
- **Query URL:** `http://opengtindb.org/?ean=[ean]&cmd=query&queryid=[userid]`. https works too. Docs say 8 or 13 digits.
- **queryid** (archived userid.php):
  - Businesses: contract only, at least 10,000 queries/day, about €190 + VAT per 6 months, paid in advance.
  - Private users: up to 500 queries/day "mit einer Abfrageverzögerung" (with a query delay), after a donation of at least €35 to "Küste gegen Plastik" and emailing the proof. IDs that go unused for a long time are deleted.
  - Public test ID `400000000` (FAQ): shared by everyone, so the limit is quickly reached and the API returns error 5 for the rest of the day. It was exhausted today. **Do not ship it as a working default.** The user must supply their own ID.
- **Response format:** Plain text in ISO-8859-1, `key=value` lines. The response starts with `error=N` and a `---` line; each record follows and ends with `---`.
  - Several records can follow, sorted by relevance.
  - Field order is not fixed and new fields may appear, so parse by key.
  - Documented example:
    ```
    error=0
    ---
    name=Natürliches Mineralwasser
    detailname=Bad Vilbeler RIED Quelle
    vendor=H. Kroner GmbH & CO. KG
    maincat=Getränke, Alkohol
    subcat=
    contents=19
    pack=1
    descr=Natürliches Mineralwasser mit Kohlensäure versetzt
    origin=Deutschland
    validated=25 %
    ---
    ```
  - `name` = generic product type; `detailname` = actual product name (often includes the size, e.g. "…, 580g"). There are no separate quantity or nutrition fields.
  - The fixed category list has 26 main categories with sub-lists (e.g. "Getränke, Alkohol" > "Mineralwasser").
- **contents bit flags:** 1 lactose-free, 2 caffeine-free, 4 dietetic food, 8 gluten-free, 16 fructose-free, 32 organic (EU organic regulation), 64 Fairtrade, 128 vegetarian, 256 vegan, 512 microplastics warning, 1024 mineral oil warning, 2048 nicotine warning.
- **pack bit flags:** 1 mostly plastic, 2 mostly composite material, 4 mostly paper/cardboard, 8 mostly glass/ceramic, 16 mostly metal, 32 unpackaged (always with 64), 64 completely plastic-free, 128 excessive packaging, 256 appropriately sparing packaging, 512 deposit/reusable.
- **Error codes:** 0 OK, 1 not found, 2 checksum error, 3 bad EAN format, 4 internal-use EAN (in-store/coupon), 5 access limit exceeded, 6 no product name, 7 product name too long (max 20 characters), 8 bad main category id, 9 bad sub category id, 10 illegal data in vendor field, 11 illegal data in description field, 12 data already submitted, 13 queryid missing or wrong / not enabled for this function, 14 unknown command.
- **Terms:** **No open data licence is stated anywhere** (imprint: no warranty, venue Munich). The FAQ says a dump is impossible. Treat the data as proprietary under a per-user access agreement. Caching and copying rights are **unverified**. There are no images.
- **Gotchas:**
  - ISO-8859-1 declared, but the live home page showed UTF-8 shown as Latin-1 ("GewÃ¼rzgurken"). Detect: try UTF-8 first, fall back to Latin-1.
  - Leading line break before `error=`.
  - 12-digit UPC is not documented (8 or 13 only), so pad to 13.

### USDA FoodData Central (branded foods)

- **Status:** Alive.
  - `GET https://api.nal.usda.gov/fdc/v1/foods/search?api_key=KEY&query=009800800124&dataType=Branded&pageSize=2` → 200 `{totalHits, currentPage, totalPages, foods:[{fdcId, description, brandOwner, brandName, gtinUpc, servingSize, servingSizeUnit, packageWeight, brandedFoodCategory, …}], …}`
  - Unknown GTIN → 200 with `totalHits:0, foods:[]`. `GET /fdc/v1/food/99999999` → 404.
  - `/fdc/v1/food/{fdcId}` (optionally `format=abridged`) gives the details.
- **Barcode lookup** is not documented in the API guide but works as a keyword query.
  - Matching is on the stored `gtinUpc` string, which can be 12, 13 or 14 digits.
  - 12-digit `009800800124` matched; the 14-digit padded form returned 0 hits.
  - **Try the 12-digit UPC, the 13-digit form and the original, and keep only hits with exact `gtinUpc` equality.**
  - Mostly US products; 3017620422003 and 049000050103 were not found.
- **Authentication:** api.data.gov key, free signup at `fdc.nal.usda.gov/api-key-signup`; key goes in the query string `api_key=`.
  - Docs: 1,000 req/hour/IP by default, then 429 and a 1-hour block. DEMO_KEY: 30/hour, 50/day per IP.
  - **Live DEMO_KEY responses carried `X-Ratelimit-Limit: 10`.**
  - The docs say exposed keys are deactivated. **Each installation needs its own free key**; don't ship one.
- **Licence:** CC0 1.0 public domain. Citation is requested, not required: "U.S. Department of Agriculture, Agricultural Research Service. FoodData Central, 2019. fdc.nal.usda.gov." No images.
- **Field paths:**
  - Name: `description` (upper case).
  - Brand: `brandName` / `brandOwner`.
  - Package: `packageWeight` (string, e.g. "22 oz/624 g"; must be parsed).
  - Category: `brandedFoodCategory` (English).
  - Nutrition: `foodNutrients[].nutrient.number`, `.amount` per 100 g/ml. Numbers: 208 kcal, 268 kJ, 204 fat, 606 saturated fat, 205 carbohydrates, 269 sugars, 291 fibre, 203 protein, 307 sodium in mg (salt ≈ Na × 2.5 / 1000 g).
  - Per serving: `labelNutrients.*.value` with `servingSize`/`servingSizeUnit`.
  - In search results `servingSizeUnit` can be "GRM" instead of "g".

### UPCitemdb (free trial)

- **Status:** Alive, no key needed.
  - `GET https://api.upcitemdb.com/prod/trial/lookup?upc=049000050103` → 200 `{code:"OK", total, offset, items:[{ean, upc, title, description, brand, model, color, size, dimension, weight, category, images[], offers[]…}]}`
  - Unknown code: **200** `{"code":"OK","total":0,"offset":0,"items":[]}`. The docs say 404 NOT_FOUND.
  - Error codes (docs): 400 INVALID_QUERY/INVALID_UPC, 404 NOT_FOUND, 429 EXCEED_LIMIT/TOO_FAST.
- **Limits:** 100 requests/day (40 of them search) and 6/min burst, "primarily … per IP". Headers `X-RateLimit-Limit/Remaining/Reset`.
- **Terms** (devs.upcitemdb.com/termsofservice): only cover paid DEV/PRO plans — "limited, non-exclusive, non-transferable… solely for Customer's operations". No data licence, nothing on caching. Images are retailer hotlinks (Walmart, Target…), so they are third-party copyright.
- **Data quality is poor.** 5449000000996 came back as "2 Packs Of 24 X 330ml Coke Cans", category "Media > DVDs & Videos". No nutrition, no German.

### EAN-Search.org

- `GET https://api.ean-search.org/api?op=barcode-lookup&ean=…&format=json&token=…` → without token **401** `[{ "error" : "Invalid token" }]`.
- No free plan: trial is 100 queries/month for €1 in the first month, then €9/month ("Trial once per person"); Pro €19/month. Docs page returned 403 to my fetcher.
- Terms **unverified**.

### Barcode Lookup (barcodelookup.com)

- `https://api.barcodelookup.com/v3/products?barcode=…&key=…`. Without a key: 403 (Cloudflare HTML page).
- Paid only: Starter $99/month for 5,000 calls. A "free test account" is mentioned but its limits aren't stated.
- Terms **unverified**.

### Go-UPC

- `GET https://go-upc.com/api/v1/code/{code}` with `Authorization: Bearer KEY`. Without a key: 401 `{"message":"Access to the API requires an API key…"}`.
- Cheapest plan: Developer, 74.95/month for 5,000 requests. A trial key is available on request.
- Terms **unverified**.

### Nutritionix

- `GET https://trackapi.nutritionix.com/v2/search/item?upc=…` → 401 `{"message":"request requires x-app-id and x-app-key headers"}`.
- Their business page returned 402 to my fetcher. Only secondary sources (dated 2026-11) say the public free tier was removed and pricing starts at about $299/month: **unverified**.

### GS1 Verified by GS1 / GEPIR

- GEPIR has been replaced by Verified by GS1 (gepir.gs1.org).
- Free web lookup: 30 queries/day. API access only through national GS1 member organisations, membership needed in some countries (e.g. Australia, Sweden).
- The terms-of-use PDF returned 403, so details are **unverified**.
- Data is mostly brand, company and GTIN validity; no nutrition. Not usable.

### brocade.io

- **Dead:** DNS for `brocade.io` and `www.brocade.io` does not resolve.

### Other options

- **Open Food Facts mirrors:** The only legitimate bulk source is OFF's own data exports (data dumps, AWS images dataset). Running a local mirror is possible under ODbL but is not a lookup API.
- **German/EU open product databases:** I found nothing alive beyond opengtindb.

---

### Recommendation

| Service | Built-in | Key needed | Reason |
|---|---|---|---|
| Open Food Facts | yes (mandatory) | no (UA required) | ODbL/DbCL/CC BY-SA; caching and image copy allowed with attribution and share-alike; 15 req/min |
| Open Beauty Facts | yes (mandatory) | no | Same interface and licence; product lives in one database, use the `product_type` 404/302 |
| Open Products Facts | yes (mandatory) | no | Same |
| Open Pet Food Facts | yes (same class, host parameter) | no | Same interface (verified live) |
| opengtindb.org | yes (mandatory), disabled until configured | **yes, user's own queryid** (€35 donation or paid) | Test ID 400000000 exhausted; docs removed from live site; no open licence. Keep cached data per installation and don't redistribute |
| USDA FoodData Central | yes, opt-in | yes (free api.data.gov key per installation; never ship DEMO_KEY) | CC0, stable, nutrition per 100 g; mostly US GTINs, exact `gtinUpc` filter required |
| UPCitemdb trial | no → generic JSON provider | no (trial) / yes (paid) | Terms don't cover the free plan; retailer images are third-party copyright; poor data quality |
| EAN-Search.org | no → generic | yes, paid | No free plan |
| Barcode Lookup | no → generic | yes, paid | Paid only |
| Go-UPC | no → generic | yes, paid | Paid only |
| Nutritionix | no → generic | yes, paid (free tier reportedly gone, unverified) | Paid |
| GS1 Verified by GS1 | no | membership | API only for GS1 members; no product details useful for a form |
| brocade.io | no | – | Service gone |

Shared provider rule: when a 12-digit UPC-A is scanned, try the 13-digit form with a leading 0. Open Food Facts normalizes this itself; USDA needs the 12-digit form.

### Test fixtures

**A. Open Food Facts: `GET /api/v3/product/4000417025005`, trimmed from a live response (legacy `nutriments` shape)**
```json
{"code":"4000417025005","status":"success",
 "result":{"id":"product_found","lc_name":"Product found","name":"Product found"},
 "product":{"code":"4000417025005","product_type":"food","lang":"nl",
  "product_name":"RITTER SPORT marsepein","product_name_de":"Marzipan",
  "generic_name_de":"Gefüllte, dunkle Halbbitterschokolade mit Edel-Marzipan (44%)",
  "brands":"Ritter Sport","quantity":"100g","product_quantity":100,"product_quantity_unit":"g",
  "categories_tags":["en:snacks","en:sweet-snacks","en:cocoa-and-its-products","en:chocolates","nl:Koeken/Chocolade/Snoep"],
  "nutrition_data_per":"100g","serving_size":"1 Cube (6.52 g)",
  "image_front_url":"https://images.openfoodfacts.org/images/products/400/041/702/5005/front_en.237.400.jpg",
  "image_front_small_url":"https://images.openfoodfacts.org/images/products/400/041/702/5005/front_en.237.200.jpg",
  "nutriments":{"energy-kj_100g":2069,"energy-kcal_100g":496,"fat_100g":27,"saturated-fat_100g":11,
   "carbohydrates_100g":52,"sugars_100g":51,"fiber_100g":6.2,"proteins_100g":7,"salt_100g":0.01}},
 "errors":[],"warnings":[]}
```

**B. Open Food Facts: `/api/v3.5/product/3017620422003?fields=nutrition`, excerpt of the new nutrition shape (from a live response)**
```json
{"code":"3017620422003","errors":[],"product":{"nutriments":{},"nutrition":{"aggregated_set":{
 "per":"100g","preparation":"as_sold","nutrients":{
  "carbohydrates":{"source":"manufacturer","source_index":0,"source_per":"100g","unit":"g","value":57.5},
  "added-sugars":{"source":"packaging","source_index":2,"source_per":"100g","unit":"g","value":52.13}}},
 "input_sets":[]}},"result":{"id":"product_found"},"status":"success","warnings":[]}
```
`input_sets` and other nutrients omitted. In the live response the energy, fat and other entries have the same shape.

**C. Open Food Facts, not found (live)**
```json
{"code":"4099512736480","errors":[{"field":{"id":"code","value":"4099512736480"},"impact":{"id":"failure","lc_name":"Failure","name":"Failure"},"message":{"id":"product_not_found","lc_name":"","name":""}}],"result":{"id":"product_not_found","lc_name":"Product not found","name":"Product not found"},"status":"failure","warnings":[]}
```
HTTP 404.

**D. Wrong sister database (live, HTTP 404); OFF v3 for a beauty product**
```json
{"code":"4066447341942","errors":[{"field":{"id":"product_type","value":"beauty"},"impact":{"id":"failure"},"message":{"id":"product_found_with_a_different_product_type"}}],"result":{"id":"product_found_with_a_different_product_type"},"status":"failure","warnings":[]}
```

**E. Open Beauty Facts v2 (live)**
```json
{"code":"4066447341942","status":1,"status_verbose":"product found","product":{"brands":"Balea",
 "categories_tags":["de:deocreme","de:drogerie-produkt","fr:Cosmétique"],"code":"4066447341942","lang":"de",
 "image_front_url":"https://images.openbeautyfacts.org/images/products/406/644/734/1942/front_de.7.400.jpg",
 "nutrition":{"input_sets":[]},"nutrition_data_per":"serving",
 "product_name":"Deocreme mit Natron und Zink","product_name_de":"Deocreme mit Natron und Zink",
 "product_quantity":50,"product_quantity_unit":"ml","quantity":"50 ml"}}
```

**F. opengtindb: from the archived docs.** No live success was possible; serve it as ISO-8859-1 bytes.
```
\nerror=0\n---\nname=Natürliches Mineralwasser\ndetailname=Bad Vilbeler RIED Quelle\nvendor=H. Kroner GmbH & CO. KG\nmaincat=Getränke, Alkohol\nsubcat=\ncontents=19\npack=1\ndescr=Natürliches Mineralwasser mit Kohlensäure versetzt\norigin=Deutschland\nvalidated=25 %\n---\n
```
- Limit reached (live): `\nerror=5\n---\n`
- Not found, from the docs: `error=1` then `---`. The exact layout is **unverified**.

**G. USDA FDC: `GET /fdc/v1/food/2026852`, trimmed from a live response (found via search `query=009800800124&dataType=Branded`)**
```json
{"fdcId":2026852,"dataType":"Branded","description":"NUTELLA FERRERO WITH BREADSTICKS",
 "brandOwner":"Ferrero U.S.A., Incorporated","brandName":"NUTELLA FERRERO","gtinUpc":"009800800124",
 "packageWeight":"22 oz/624 g","servingSize":52.0,"servingSizeUnit":"g","householdServingFullText":"1 CONTAINER",
 "brandedFoodCategory":"Crackers & Biscotti","marketCountry":"United States",
 "foodNutrients":[
  {"nutrient":{"number":"208","name":"Energy","unitName":"kcal"},"amount":519.0},
  {"nutrient":{"number":"204","name":"Total lipid (fat)","unitName":"g"},"amount":26.92},
  {"nutrient":{"number":"606","name":"Fatty acids, total saturated","unitName":"g"},"amount":9.62},
  {"nutrient":{"number":"205","name":"Carbohydrate, by difference","unitName":"g"},"amount":65.38},
  {"nutrient":{"number":"269","name":"Total Sugars","unitName":"g"},"amount":44.23},
  {"nutrient":{"number":"291","name":"Fiber, total dietary","unitName":"g"},"amount":3.8},
  {"nutrient":{"number":"203","name":"Protein","unitName":"g"},"amount":7.69},
  {"nutrient":{"number":"307","name":"Sodium, Na","unitName":"mg"},"amount":250.0}],
 "labelNutrients":{"calories":{"value":270},"fat":{"value":14.0},"protein":{"value":4.0},"sodium":{"value":130}}}
```
`foodNutrients` amounts are per 100 g; `labelNutrients` are per serving. There was no kJ entry (268) for this product. The search response with no hits is `{"totalHits":0,"currentPage":1,"totalPages":0,"foods":[],…}` with HTTP 200.

### Unverified items

- The HTTP status code of the Open Food Facts rate-limit response.
- Rate limits for the sister databases.
- The exact not-found body from opengtindb.
- Why my opengtindb requests started timing out.
- Terms for EAN-Search, Barcode Lookup and Go-UPC.
- The Nutritionix free-tier removal.
- GS1 terms details.

### Sources (primary)

- openfoodfacts.github.io/openfoodfacts-server/api/ (versions, UA, limits, staging)
- openfoodfacts.github.io/documentation/docs/Product-Opener/api/ref-api-and-product-schema-change-log/
- openfoodfacts.github.io/openfoodfacts-server/api/how-to-download-images/
- world.openfoodfacts.org/terms-of-use and the matching pages of the three sister sites
- Wayback snapshots of opengtindb.org/api.php, faq.php, userid.php and imprint.php (2026-07/08)
- fdc.nal.usda.gov/api-guide/
- upcitemdb.com/wp/docs/main/development/ (api-rate-limits, responses) and devs.upcitemdb.com/termsofservice
- ean-search.org/ean-database-api.html
- barcodelookup.com/api
- go-upc.com/plans/api
- Secondary only: search results for Nutritionix and GS1.
