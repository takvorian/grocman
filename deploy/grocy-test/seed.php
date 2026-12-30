<?php

/*
 * Fills the Grocy test instance with a made-up household that holds every case the import has to map (FM-IMP-3).
 * Run by "grocy.sh seed" inside the Grocy container, with the API key to use in GROCY_KEY.
 *
 * Everything goes through Grocy's own API, as if the household had used Grocy, so master data, stock and journal hang
 * together the way Grocy writes them. The order of the requests decides the numbers of the records: append, do not
 * insert, if the numbers in the recordings are to stay.
 *
 * Dates: what Grocy reckons from "today" (opening, freezing, thawing, default due days) lies at most 400 days around the
 * day of the run. Dates given here lie before 2025 or after 2034, so that normalise.php can tell the two apart.
 */

declare(strict_types=1);

const API = 'http://127.0.0.1/api/';
const NEVER = '2999-12-31';

/** Sends one request; ends the script when Grocy refuses it. */
function send(string $method, string $path, ?string $body, string $type, string $key): mixed
{
    $context = stream_context_create(['http' => [
        'method' => $method,
        'header' => "GROCY-API-KEY: $key\r\nContent-Type: $type\r\n",
        'content' => $body ?? '',
        'ignore_errors' => true,
    ]]);
    $answer = file_get_contents(API . $path, false, $context);
    $status = (int) explode(' ', $http_response_header[0] ?? 'none 0')[1];
    if ($status < 200 || $status > 299) {
        fwrite(STDERR, "ERROR: $method $path answered $status: $answer\nRequest: $body\n");
        exit(1);
    }
    return json_decode((string) $answer, true);
}

function request(string $method, string $path, array $fields = [], ?string $key = null): mixed
{
    $body = json_encode((object) $fields, JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR);
    return send($method, $path, $body, 'application/json', $key ?? getenv('GROCY_KEY'));
}

function create(string $entity, array $fields): int
{
    return (int) request('POST', "objects/$entity", $fields)['created_object_id'];
}

function change(string $entity, int $id, array $fields): void
{
    request('PUT', "objects/$entity/$id", $fields);
}

function remove(string $entity, int $id): void
{
    request('DELETE', "objects/$entity/$id");
}

/** One booking; returns the rows of the journal it wrote. */
function book(string $action, int $product, array $fields, ?string $key = null): array
{
    return request('POST', "stock/products/$product/$action", $fields, $key);
}

/** A purchase; returns the stock_id of its (first) stock entry. */
function buy(int $product, float $amount, array $fields = [], ?string $key = null): string
{
    return book('add', $product, ['amount' => $amount, 'transaction_type' => 'purchase'] + $fields, $key)[0]['stock_id'];
}

function undoBooking(array $rows): void
{
    request('POST', 'stock/bookings/' . $rows[0]['id'] . '/undo');
}

function undoTransaction(array $rows): void
{
    request('POST', 'stock/transactions/' . $rows[0]['transaction_id'] . '/undo');
}

/** The row of "stock" with this stock_id (at this location). */
function entry(string $stockId, ?int $location = null): array
{
    $at = $location === null ? '' : "&query[]=location_id=$location";
    return request('GET', "objects/stock?query[]=stock_id=$stockId$at")[0];
}

function idOf(string $entity, string $name): int
{
    return request('GET', "objects/$entity?query[]=name=" . rawurlencode($name))[0]['id'];
}

/** Stores an API key where Grocy keeps them: its API can only make one for a user who is signed in on its pages. */
function storeKey(int $user, string $key): string
{
    $database = new PDO('sqlite:/config/data/grocy.db', options: [PDO::ATTR_TIMEOUT => 10]);
    $database->prepare('INSERT INTO api_keys (api_key, user_id, expires, description) SELECT ?, ?, ?, ?'
        . ' WHERE NOT EXISTS (SELECT 1 FROM api_keys WHERE api_key = ?)')
        ->execute([$key, $user, '2999-12-31 23:59:59', 'grocy.sh', $key]);
    return $key;
}

function user(string $name, string $firstName, string $lastName): int
{
    request('POST', 'users', ['username' => $name, 'first_name' => $firstName, 'last_name' => $lastName,
        'password' => 'grocy-test']);
    return array_column(request('GET', 'users'), 'id', 'username')[$name];
}

storeKey(1, getenv('GROCY_KEY'));
if (count(request('GET', 'objects/products')) > 0) {
    fwrite(STDERR, "ERROR: this instance is filled already; start a fresh one: grocy.sh down, up, seed\n");
    exit(1);
}

// --- users: besides Grocy's own "admin" one who books too, and one who has booked and is deleted at the end ----------

$secondUser = user('mitbewohner', 'Mika', 'Beispiel');
$formerUser = user('frueher', '', '');
$second = storeKey($secondUser, getenv('GROCY_KEY') . '-2');
$former = storeKey($formerUser, getenv('GROCY_KEY') . '-3');

// --- quantity units and conversions that hold for every product --------------------------------------------------

$piece = idOf('quantity_units', 'Stück'); // these two and the location are there in every German Grocy
$pack = idOf('quantity_units', 'Packung');
$gram = create('quantity_units', ['name' => 'Gramm', 'name_plural' => 'Gramm']);
$kilogram = create('quantity_units', ['name' => 'Kilogramm', 'name_plural' => 'Kilogramm', 'description' => '1.000 g']);
$millilitre = create('quantity_units', ['name' => 'Milliliter', 'name_plural' => 'Milliliter']);
$litre = create('quantity_units', ['name' => 'Liter', 'name_plural' => 'Liter']);
$can = create('quantity_units', ['name' => 'Dose', 'name_plural' => 'Dosen']);
$jar = create('quantity_units', ['name' => 'Glas', 'name_plural' => 'Gläser']);
$bottle = create('quantity_units', ['name' => 'Flasche', 'name_plural' => 'Flaschen']);
$crate = create('quantity_units', ['name' => 'Kasten', 'name_plural' => 'Kästen', 'description' => 'Getränkekasten']);
$bag = create('quantity_units', ['name' => 'Beutel', 'name_plural' => 'Beutel']);
$slice = create('quantity_units', ['name' => 'Slice', 'name_plural' => 'Slices']);
$net = create('quantity_units', ['name' => 'Netz']); // no plural
$pound = create('quantity_units', ['name' => 'Pfund', 'name_plural' => 'Pfund', 'active' => 0]);

// Grocy adds the opposite direction of each by itself.
create('quantity_unit_conversions', ['from_qu_id' => $kilogram, 'to_qu_id' => $gram, 'factor' => 1000]);
create('quantity_unit_conversions', ['from_qu_id' => $litre, 'to_qu_id' => $millilitre, 'factor' => 1000]);
create('quantity_unit_conversions', ['from_qu_id' => $pound, 'to_qu_id' => $gram, 'factor' => 500]);

// --- locations, stores, product groups ------------------------------------------------------------------------------

$fridge = idOf('locations', 'Kühlschrank');
$freezer = create('locations', ['name' => 'Gefrierschrank', 'description' => 'Drei Schubladen', 'is_freezer' => 1]);
$pantry = create('locations', ['name' => 'Vorratskammer']);
$cellar = create('locations', ['name' => 'Keller', 'description' => 'Regal links']);
$shelf = create('locations', ['name' => 'Spice shelf']);
create('locations', ['name' => 'Gartenlaube', 'active' => 0]);
$formerLocation = create('locations', ['name' => 'Alter Schrank']);

$supermarket = create('shopping_locations', ['name' => 'Supermarkt am Beispielplatz']);
$market = create('shopping_locations', ['name' => 'Wochenmarkt', 'description' => 'Samstags bis 13 Uhr']);
$drinks = create('shopping_locations', ['name' => 'Getränkemarkt Beispiel']);
$corner = create('shopping_locations', ['name' => 'Example Corner Shop']);
create('shopping_locations', ['name' => 'Hofladen Beispiel', 'active' => 0]);
$formerStore = create('shopping_locations', ['name' => 'Kiosk Beispiel']);

$canned = create('product_groups', ['name' => 'Konserven']);
$dairy = create('product_groups', ['name' => 'Milchprodukte', 'description' => 'Auch Käse']);
$produce = create('product_groups', ['name' => 'Obst & Gemüse']);
$beverages = create('product_groups', ['name' => 'Getränke']);
$bakery = create('product_groups', ['name' => 'Backwaren']);
$frozen = create('product_groups', ['name' => 'Tiefkühlkost']);
$staples = create('product_groups', ['name' => 'Grundnahrungsmittel']);
$spices = create('product_groups', ['name' => 'Spices']);
create('product_groups', ['name' => 'Tierbedarf', 'active' => 0]);
$formerGroup = create('product_groups', ['name' => 'Aktionsware']);

// A field of the household's own at the products: every product then has a property "userfields".
create('userfields', ['entity' => 'products', 'name' => 'herkunft', 'caption' => 'Herkunft', 'type' => 'text-single-line']);

// --- products ----------------------------------------------------------------------------------------------------------

/** A product with stock unit $stock; the purchase unit is the same unless the fields say otherwise. */
function product(string $name, int $location, int $stock, array $fields = []): int
{
    return create('products', $fields + [
        'name' => $name, 'location_id' => $location, 'qu_id_stock' => $stock, 'qu_id_purchase' => $stock,
    ]);
}

/** "1 $from = $factor $to" for one product. */
function convert(int $product, int $from, int $to, float $factor): void
{
    $direct = "objects/quantity_unit_conversions?query[]=product_id=$product&query[]=from_qu_id=$from&query[]=to_qu_id=$to";
    $existing = request('GET', $direct);
    $fields = ['product_id' => $product, 'from_qu_id' => $from, 'to_qu_id' => $to, 'factor' => $factor];
    if ($existing === []) {
        create('quantity_unit_conversions', $fields);
    } else { // Grocy made a conversion 1:1 by itself when the product was created
        change('quantity_unit_conversions', $existing[0]['id'], $fields);
    }
}

$tomatoes = product('Tomaten, gehackt', $pantry, $can, [
    'product_group_id' => $canned, 'shopping_location_id' => $supermarket, 'min_stock_amount' => 4,
    'default_best_before_days' => 365, 'default_best_before_days_after_open' => 3, 'calories' => 95,
    'default_consume_location_id' => $fridge, 'move_on_open' => 1,
]);
// Purchase and stock unit differ, with a conversion of its own; energy per gram.
$flour = product('Weizenmehl', $pantry, $gram, [
    'product_group_id' => $staples, 'qu_id_purchase' => $pack, 'min_stock_amount' => 500.5, 'calories' => 3.4,
    'default_best_before_days' => 300, 'quick_consume_amount' => 250, 'quick_open_amount' => 1000,
]);
convert($flour, $pack, $gram, 1000);
// Purchase and stock unit differ, without a conversion: Grocy makes one of 1:1 by itself.
$milk = product('Milch', $fridge, $litre, [
    'product_group_id' => $dairy, 'qu_id_purchase' => $pack, 'min_stock_amount' => 2, 'calories' => 640,
    'default_best_before_days' => 10, 'default_best_before_days_after_open' => 3, 'shopping_location_id' => $supermarket,
]);
// A use-by date; freezing and thawing.
$mince = product('Hackfleisch', $fridge, $gram, [
    'qu_id_purchase' => $pack, 'due_type' => 2, 'default_best_before_days' => 2,
    'default_best_before_days_after_open' => 1, 'default_best_before_days_after_freezing' => 90,
    'default_best_before_days_after_thawing' => 1, 'calories' => 2.4,
]);
convert($mince, $pack, $gram, 500);
// Never due (-1), not checked in recipes, energy 0.
$salt = product('Salz', $shelf, $gram, [
    'product_group_id' => $spices, 'default_best_before_days' => -1, 'not_check_stock_fulfillment_for_recipes' => 1,
    'calories' => 0, 'qu_id_purchase' => $kilogram,
]);
// Weighed together with its jar.
$rice = product('Reis im Vorratsglas', $pantry, $gram, [
    'product_group_id' => $staples, 'enable_tare_weight_handling' => 1, 'tare_weight' => 450.5,
    'default_best_before_days' => 365,
]);
// A parent without stock of its own, whose children's minimum stock is added up.
$yoghurt = product('Joghurt', $fridge, $piece, [
    'product_group_id' => $dairy, 'no_own_stock' => 1, 'cumulate_min_stock_amount_of_sub_products' => 1,
    'min_stock_amount' => 3,
]);
$plainYoghurt = product('Naturjoghurt', $fridge, $piece, [
    'product_group_id' => $dairy, 'parent_product_id' => $yoghurt, 'default_best_before_days' => 21,
]);
$berryYoghurt = product('Erdbeerjoghurt', $fridge, $piece, [
    'product_group_id' => $dairy, 'parent_product_id' => $yoghurt, 'default_best_before_days' => 21,
]);
// A parent with stock of its own and a child with another stock unit.
$cheese = product('Käse', $fridge, $gram, ['product_group_id' => $dairy, 'min_stock_amount' => 200]);
$gouda = product('Gouda in Scheiben', $fridge, $slice, [
    'product_group_id' => $dairy, 'parent_product_id' => $cheese, 'default_best_before_days' => 28,
]);
convert($gouda, $slice, $gram, 25);
// Four different units: bought in crates, kept in bottles, consumed in millilitres, prices per litre.
$juice = product('Apfelsaft', $cellar, $bottle, [
    'product_group_id' => $beverages, 'shopping_location_id' => $drinks, 'qu_id_purchase' => $crate,
    'qu_id_consume' => $millilitre, 'qu_id_price' => $litre, 'default_purchase_price_type' => 3, 'min_stock_amount' => 6,
    'default_best_before_days' => 200, 'default_best_before_days_after_open' => 7,
]);
convert($juice, $crate, $bottle, 6);
convert($juice, $bottle, $litre, 0.75);
$jam = product('Erdbeermarmelade', $pantry, $jar, [
    'default_best_before_days' => 365, 'default_best_before_days_after_open' => 30,
    'default_consume_location_id' => $fridge, 'move_on_open' => 1, 'treat_opened_as_out_of_stock' => 0,
]);
// Never due once it is frozen (-1).
$peas = product('Erbsen, tiefgekühlt', $freezer, $bag, [
    'product_group_id' => $frozen, 'default_best_before_days' => 365, 'default_best_before_days_after_freezing' => -1,
    'default_best_before_days_after_thawing' => 2, 'default_consume_location_id' => $freezer,
]);
$lettuce = product('Kopfsalat', $fridge, $piece, [
    'product_group_id' => $produce, 'should_not_be_frozen' => 1, 'default_best_before_days' => 4,
    'shopping_location_id' => $market,
]);
$bread = product('Bauernbrot', $pantry, $piece, [
    'product_group_id' => $bakery, 'default_best_before_days' => 5, 'default_best_before_days_after_freezing' => 60,
    'default_best_before_days_after_thawing' => 3,
]);
$honey = product('Blütenhonig', $pantry, $jar, ['default_best_before_days' => 365, 'qu_id_purchase' => $jar]);
// The fields of Grocy's label printer: one label per booking and one per unit.
$oil = product('Olivenöl', $pantry, $bottle, [
    'default_stock_label_type' => 1, 'auto_reprint_stock_label' => 1, 'default_best_before_days' => 365,
]);
$eggs = product('Eier', $fridge, $piece, [
    'qu_id_purchase' => $pack, 'default_stock_label_type' => 2, 'disable_open' => 1, 'default_best_before_days' => 28,
    'calories' => 77.5,
]);
convert($eggs, $pack, $piece, 6);
// Formatted text, as Grocy's editor writes it.
$tea = product('Pfefferminztee', $pantry, $bag, [
    'product_group_id' => $beverages,
    'description' => '<p>Zieht <b>8 Minuten</b>.</p><ul><li>Rand &amp; Etikett aufheben</li></ul>',
    'default_best_before_days' => 365,
]);
$beans = product('Baked beans', $pantry, $can, ['product_group_id' => $canned, 'default_best_before_days' => 365]);
$toothpicks = product('Zahnstocher', $pantry, $pack, ['hide_on_stock_overview' => 1, 'default_best_before_days' => -1]);
// Never booked, nothing but what Grocy demands.
$minimal = product('Backpulver', $pantry, $bag);
$soup = product('Instantsuppe', $pantry, $bag, ['product_group_id' => $formerGroup]);
$butter = product('Butter', $fridge, $pack, ['product_group_id' => $dairy, 'default_best_before_days' => 40]);
convert($butter, $pack, $gram, 250);
$pasta = product('Spaghetti', $pantry, $gram, ['product_group_id' => $staples, 'default_best_before_days' => 365]);
$pastaTwice = product('Spaghetti (doppelt angelegt)', $pantry, $gram, ['default_best_before_days' => 365]);
$lasagne = product('Lasagne, selbst gemacht', $freezer, $piece, ['default_best_before_days' => 3,
    'default_best_before_days_after_freezing' => 120]);
$onions = product('Zwiebeln "rot" <mild>', $cellar, $gram, [
    'product_group_id' => $produce, 'qu_id_purchase' => $net, 'shopping_location_id' => $market,
    'default_best_before_days' => 30,
]);
convert($onions, $net, $gram, 1000);
$gone = product('Versehentlich angelegt', $pantry, $piece);

request('PUT', "userfields/products/$honey", ['herkunft' => 'Beispieltal']);

// The picture: the name is given by the client, in the address it is written in Base64.
$pictureName = 'k3vq0honig.png';
send('PUT', 'files/productpictures/' . rawurlencode(base64_encode($pictureName)),
    file_get_contents(__DIR__ . '/product.png'), 'application/octet-stream', getenv('GROCY_KEY'));
change('products', $honey, ['picture_file_name' => $pictureName]);

// --- barcodes (made-up numbers; the GTINs start with 2, which is for use inside a shop) ----------------------------

create('product_barcodes', ['product_id' => $tomatoes, 'barcode' => '2000000000015', 'qu_id' => $can, 'amount' => 1,
    'shopping_location_id' => $supermarket, 'last_price' => 0.89]);
create('product_barcodes', ['product_id' => $tomatoes, 'barcode' => '2000000000022', 'qu_id' => $can, 'amount' => 3,
    'shopping_location_id' => $supermarket, 'last_price' => 2.49, 'note' => 'Dreierpack']);
create('product_barcodes', ['product_id' => $tomatoes, 'barcode' => '20000004']); // no amount, no store
create('product_barcodes', ['product_id' => $flour, 'barcode' => '2000000000039', 'qu_id' => $pack, 'amount' => 1]);
create('product_barcodes', ['product_id' => $flour, 'barcode' => '2000000000046', 'qu_id' => $kilogram, 'amount' => 2.5]);
create('product_barcodes', ['product_id' => $milk, 'barcode' => '2000000000053', 'qu_id' => $litre, 'amount' => 1,
    'last_price' => 1.19]);
create('product_barcodes', ['product_id' => $juice, 'barcode' => '2000000000060', 'qu_id' => $crate, 'amount' => 1,
    'shopping_location_id' => $drinks]);
create('product_barcodes', ['product_id' => $juice, 'barcode' => '2000000000077', 'qu_id' => $bottle, 'amount' => 1]);
create('product_barcodes', ['product_id' => $onions, 'barcode' => 'MARKT-Zwiebel 1']); // a text, not a GTIN
create('product_barcodes', ['product_id' => $beans, 'barcode' => '200000000004', 'qu_id' => $can, 'amount' => 1]);
create('product_barcodes', ['product_id' => $pastaTwice, 'barcode' => '2000000000084', 'qu_id' => $gram, 'amount' => 500]);
// Unique for Grocy, which compares the text as it is; the same number for whoever reads both as a GTIN.
create('product_barcodes', ['product_id' => $berryYoghurt, 'barcode' => '2000000000091', 'qu_id' => $piece, 'amount' => 1]);
create('product_barcodes', ['product_id' => $plainYoghurt, 'barcode' => '02000000000091', 'qu_id' => $piece, 'amount' => 1]);

// --- stock and journal -------------------------------------------------------------------------------------------------

// Purchases: with price, store, note and dates of their own; several entries of one product; without price.
$first = buy($tomatoes, 6, ['price' => 0.89, 'best_before_date' => '2035-05-31', 'purchased_date' => '2024-01-13',
    'location_id' => $pantry, 'shopping_location_id' => $supermarket, 'note' => 'Aktionsregal']);
$secondCans = buy($tomatoes, 3, ['price' => 0.83, 'best_before_date' => '2036-02-28', 'purchased_date' => '2024-03-02',
    'location_id' => $cellar, 'shopping_location_id' => $supermarket], $second);
buy($tomatoes, 2, ['best_before_date' => '2036-09-30', 'purchased_date' => '2024-04-20', 'location_id' => $pantry]);
// A price per gram as Grocy's own page sends it with its default of two decimals: 0.00.
buy($flour, 1000, ['price' => '0.00', 'best_before_date' => '2035-03-31', 'purchased_date' => '2024-02-10',
    'location_id' => $pantry, 'shopping_location_id' => $supermarket]);
buy($flour, 2500, ['price' => 0.00079, 'best_before_date' => '2035-08-31', 'purchased_date' => '2024-02-24',
    'location_id' => $pantry]);
// Everything left to Grocy: due date from the default due days, location of the product, purchased today.
$milkEntry = buy($milk, 4, ['price' => 1.19, 'shopping_location_id' => $supermarket]);
// Never due: given by the default -1, and given as a date.
buy($salt, 500, ['purchased_date' => '2023-06-01', 'price' => 0.0012]);
buy($toothpicks, 1, ['best_before_date' => NEVER, 'purchased_date' => '2023-06-01']);
// Bought at a store that is deleted later, by a user who is deleted later.
buy($beans, 4, ['price' => 1.35, 'best_before_date' => '2035-11-30', 'purchased_date' => '2024-05-04',
    'location_id' => $formerLocation, 'shopping_location_id' => $formerStore], $former);

// Consumption: a part, spoiled, across several entries, one entry of the user's choice, by the second user.
book('consume', $tomatoes, ['amount' => 1]);
book('consume', $tomatoes, ['amount' => 1, 'spoiled' => true]);
book('consume', $tomatoes, ['amount' => 5.5]);
book('consume', $tomatoes, ['amount' => 1, 'stock_entry_id' => $secondCans], $second);
book('consume', $flour, ['amount' => 250]);
buy($lettuce, 1, ['price' => 1.29, 'best_before_date' => '2024-06-10', 'purchased_date' => '2024-06-06',
    'location_id' => $fridge, 'shopping_location_id' => $market]);
book('consume', $lettuce, ['amount' => 1, 'spoiled' => true]); // used up
buy($lettuce, 1, ['price' => 1.49, 'best_before_date' => '2024-07-02', 'purchased_date' => '2024-06-28']); // overdue

// Freezing: a whole entry and a part of one; thawing a part; without a rule for the due date.
$mincePack = buy($mince, 1000, ['price' => 0.0098, 'best_before_date' => '2035-01-04', 'purchased_date' => '2024-09-14',
    'location_id' => $fridge, 'shopping_location_id' => $supermarket]);
book('transfer', $mince, ['amount' => 600, 'location_id_from' => $fridge, 'location_id_to' => $freezer]);
book('transfer', $mince, ['amount' => 200, 'location_id_from' => $freezer, 'location_id_to' => $fridge]);
$loaf = buy($bread, 2, ['price' => 3.4, 'best_before_date' => '2035-01-06', 'purchased_date' => '2024-10-05',
    'location_id' => $pantry]);
book('transfer', $bread, ['amount' => 2, 'location_id_from' => $pantry, 'location_id_to' => $freezer]);
buy($peas, 3, ['price' => 1.99, 'location_id' => $freezer, 'purchased_date' => '2024-08-17']); // frozen: never due
$juiceEntry = buy($juice, 12, ['price' => 1.1583, 'best_before_date' => '2035-04-15', 'purchased_date' => '2024-07-20',
    'location_id' => $cellar, 'shopping_location_id' => $drinks]);
book('transfer', $juice, ['amount' => 2, 'location_id_from' => $cellar, 'location_id_to' => $pantry]);

// Opening: a whole entry; a part (the rest gets a new stock_id); with the move to the consume location, whole and part.
book('open', $juice, ['amount' => 2, 'stock_entry_id' => $juiceEntry, 'location_id' => $pantry]);
book('open', $milk, ['amount' => 1]);
buy($jam, 1, ['price' => 2.79, 'best_before_date' => '2035-10-01', 'purchased_date' => '2024-03-02']);
book('open', $jam, ['amount' => 1]);
buy($jam, 3, ['price' => 2.59, 'best_before_date' => '2036-10-01', 'purchased_date' => '2024-11-09']);
book('open', $jam, ['amount' => 1]);
buy($honey, 2, ['price' => 5.99, 'best_before_date' => '2036-12-31', 'purchased_date' => '2024-11-09']);
book('open', $honey, ['amount' => 1]); // no due days after opening
book('consume', $honey, ['amount' => 0.4]);

// Stocktaking: more than there was (at the last price), less, down to nothing, a product without any price.
book('inventory', $flour, ['new_amount' => 3500, 'best_before_date' => '2035-08-31', 'location_id' => $pantry,
    'note' => 'Nachgezählt']);
book('inventory', $flour, ['new_amount' => 2400]);
buy($tea, 20, ['best_before_date' => '2035-12-31', 'purchased_date' => '2024-01-05']);
book('inventory', $tea, ['new_amount' => 0]);
book('inventory', $tea, ['new_amount' => 15, 'best_before_date' => '2036-12-31']);

// Editing an entry: amount, due date, price, store, location, opened and purchase date at once; then again.
$oilEntry = buy($oil, 2, ['price' => 7.99, 'best_before_date' => '2035-06-30', 'purchased_date' => '2024-02-17',
    'location_id' => $pantry, 'shopping_location_id' => $supermarket, 'stock_label_type' => 1]);
book('consume', $oil, ['amount' => 0.5]);
request('PUT', 'stock/entry/' . entry($oilEntry)['id'], ['amount' => 1.25, 'best_before_date' => '2035-07-31',
    'price' => 8.49, 'location_id' => $cellar, 'shopping_location_id' => $corner, 'open' => true,
    'purchased_date' => '2024-02-18', 'note' => 'Umgefüllt']);
request('PUT', 'stock/entry/' . entry($oilEntry)['id'], ['amount' => 1, 'best_before_date' => '2035-07-31',
    'price' => 8.49, 'location_id' => $cellar, 'shopping_location_id' => $corner, 'open' => true,
    'purchased_date' => '2024-02-18', 'note' => 'Umgefüllt']);

// Weighed with the jar: amounts are what the scale shows, Grocy books the difference.
buy($rice, 1950.5, ['price' => 0.0025, 'best_before_date' => '2036-01-31', 'purchased_date' => '2024-04-06']);
book('consume', $rice, ['amount' => 1650.5]);
book('inventory', $rice, ['new_amount' => 1600.5]);

// One label per unit: one entry per unit, all in one transaction.
buy($eggs, 6, ['price' => 0.33, 'best_before_date' => '2035-02-01', 'purchased_date' => '2024-12-07',
    'stock_label_type' => 2]);
book('consume', $eggs, ['amount' => 2]);

// Two purchases that are alike in everything: Grocy makes them one entry and rewrites the journal for it.
$alike = ['price' => 0.0019, 'best_before_date' => '2036-04-30', 'purchased_date' => '2024-05-11',
    'location_id' => $pantry, 'shopping_location_id' => $supermarket];
buy($pasta, 500, $alike);
buy($pasta, 500, $alike);
book('consume', $pasta, ['amount' => 125]);

// Two products made one: stock, journal and barcodes of the second go to the first.
buy($pastaTwice, 1000, ['price' => 0.0021, 'best_before_date' => '2036-08-31', 'purchased_date' => '2024-06-15']);
request('POST', "stock/products/$pasta/merge/$pastaTwice");

// Children and a parent with stock of its own.
buy($plainYoghurt, 4, ['price' => 0.55, 'best_before_date' => '2035-01-20', 'purchased_date' => '2024-12-14']);
buy($berryYoghurt, 2, ['price' => 0.65, 'best_before_date' => '2035-01-18', 'purchased_date' => '2024-12-14']);
buy($gouda, 10, ['price' => 0.22, 'best_before_date' => '2035-01-25', 'purchased_date' => '2024-12-14']);
buy($cheese, 300, ['price' => 0.0129, 'best_before_date' => '2035-02-10', 'purchased_date' => '2024-12-14']);

// Another stock unit after the first bookings: Grocy converts stock and journal.
buy($butter, 2, ['price' => 2.5, 'best_before_date' => '2035-02-15', 'purchased_date' => '2024-12-14']);
book('consume', $butter, ['amount' => 0.5]);
change('products', $butter, ['qu_id_stock' => $gram]);
book('consume', $butter, ['amount' => 50]);

// A recipe: consumed, with a product as its result (Grocy's booking type "self-production").
$recipe = create('recipes', ['name' => 'Lasagne', 'description' => '<p>Schichten und <b>backen</b>.</p>',
    'base_servings' => 4, 'desired_servings' => 4, 'product_id' => $lasagne]);
create('recipes_pos', ['recipe_id' => $recipe, 'product_id' => $tomatoes, 'amount' => 1]);
create('recipes_pos', ['recipe_id' => $recipe, 'product_id' => $mince, 'amount' => 300, 'qu_id' => $gram,
    'ingredient_group' => 'Sauce', 'note' => 'gemischt']);
create('recipes_pos', ['recipe_id' => $recipe, 'product_id' => $flour, 'amount' => 50, 'variable_amount' => '2 EL',
    'ingredient_group' => 'Béchamel']);
create('recipes_pos', ['recipe_id' => $recipe, 'product_id' => $salt, 'amount' => 1, 'qu_id' => $pack,
    'only_check_single_unit_in_stock' => 1, 'not_check_stock_fulfillment' => 1]);
request('POST', "recipes/$recipe/consume");
$sauce = create('recipes', ['name' => 'Tomatensauce', 'base_servings' => 2]);
create('recipes_pos', ['recipe_id' => $sauce, 'product_id' => $tomatoes, 'amount' => 2]);
create('recipes_nestings', ['recipe_id' => $recipe, 'includes_recipe_id' => $sauce, 'servings' => 2]);
create('meal_plan', ['day' => '2035-03-05', 'type' => 'recipe', 'recipe_id' => $recipe, 'recipe_servings' => 4]);
create('meal_plan', ['day' => '2035-03-06', 'type' => 'note', 'note' => 'Reste essen']);
create('meal_plan', ['day' => '2035-03-06', 'type' => 'product', 'product_id' => $plainYoghurt, 'product_amount' => 2,
    'product_qu_id' => $piece]);

// Undone bookings, one of each kind that can be undone. The rows stay in the journal, marked; nothing is added.
$undone = book('add', $minimal, ['amount' => 10, 'price' => 0.09, 'best_before_date' => '2036-01-01',
    'purchased_date' => '2024-12-01', 'transaction_type' => 'purchase']);
undoBooking($undone);
undoBooking(book('consume', $peas, ['amount' => 1])); // the part comes back as a second row with the same stock_id
undoTransaction(book('consume', $beans, ['amount' => 4])); // used up, and back again
undoBooking(book('consume', $cheese, ['amount' => 100, 'spoiled' => true]));
undoTransaction(book('transfer', $gouda, ['amount' => 4, 'location_id_from' => $fridge, 'location_id_to' => $cellar]));
// Grocy confuses the two entries with one stock_id at the target, the opened one and the one just moved: it leaves the
// opened one with the amount -1 and keeps the other. Only the sum is right.
undoTransaction(book('transfer', $juice, ['amount' => 3, 'location_id_from' => $cellar, 'location_id_to' => $pantry]));
undoTransaction(book('open', $cheese, ['amount' => 200]));
undoBooking(book('inventory', $gouda, ['new_amount' => 12, 'best_before_date' => '2035-01-25']));
undoBooking(book('inventory', $gouda, ['new_amount' => 9]));
$edited = request('PUT', 'stock/entry/' . entry($loaf)['id'], ['amount' => 1, 'best_before_date' => '2035-01-07',
    'price' => 3.4, 'location_id' => $freezer, 'open' => false, 'purchased_date' => '2024-10-05']);
undoTransaction($edited);

// Opened stock goes first: the undone opening above has left 100 g of the cheese open, so nothing is taken from its
// child.
book('consume', $cheese, ['amount' => 100, 'allow_subproduct_substitution' => true]);

// --- what is switched off or deleted once it has been used ----------------------------------------------------------

buy($soup, 2, ['price' => 0.79, 'best_before_date' => '2024-12-24', 'purchased_date' => '2024-02-03']);
book('consume', $soup, ['amount' => 1]);
change('products', $soup, ['active' => 0]); // still in stock
remove('products', $gone);
remove('product_groups', $formerGroup);
remove('locations', $formerLocation);
remove('shopping_locations', $formerStore);
request('DELETE', "users/$formerUser");

// --- shopping lists -----------------------------------------------------------------------------------------------------

$shopping = idOf('shopping_lists', 'Einkaufszettel');
$party = create('shopping_lists', ['name' => 'Grillfest', 'description' => '<p>Für 12 Personen</p>']);
create('shopping_list', ['shopping_list_id' => $shopping, 'product_id' => $milk, 'amount' => 2]);
// Amounts of a product are in its stock unit; the unit is only the one they are shown in: this reads "2 Packungen".
create('shopping_list', ['shopping_list_id' => $shopping, 'product_id' => $flour, 'amount' => 2000, 'qu_id' => $pack]);
create('shopping_list', ['shopping_list_id' => $shopping, 'product_id' => $eggs, 'amount' => 6, 'qu_id' => $pack,
    'note' => 'Größe M', 'done' => 1]);
create('shopping_list', ['shopping_list_id' => $shopping, 'note' => 'Geburtstagskerzen', 'amount' => 1]);
create('shopping_list', ['shopping_list_id' => $party, 'product_id' => $juice, 'amount' => 12, 'qu_id' => $crate]);
create('shopping_list', ['shopping_list_id' => $party, 'note' => 'Holzkohle', 'amount' => 2, 'done' => 1]);
create('shopping_list', ['shopping_list_id' => $party, 'product_id' => $onions, 'amount' => 500, 'qu_id' => $gram]);

// --- added later, at the end, so that the numbers above stay ----------------------------------------------------------

// Two levels of parents: Grocy says it supports one, but checks it only when a product that has children gets a parent.
$nuts = product('Nüsse', $pantry, $gram, ['default_best_before_days' => 180]);
$hazelnuts = product('Haselnüsse', $pantry, $gram, ['parent_product_id' => $nuts, 'default_best_before_days' => 180]);
product('Haselnüsse, gemahlen', $pantry, $gram, ['parent_product_id' => $hazelnuts]);

// Asked for is the parent, taken is its child, which is due first and has another stock unit: 750 g are 1.5 bags.
$lentils = product('Linsen', $pantry, $gram, ['default_best_before_days' => 365]);
$redLentils = product('Rote Linsen', $pantry, $bag, ['parent_product_id' => $lentils, 'default_best_before_days' => 365]);
convert($redLentils, $bag, $gram, 500);
buy($lentils, 1000, ['price' => 0.003, 'best_before_date' => '2036-05-31', 'purchased_date' => '2024-08-03']);
buy($redLentils, 2, ['price' => 1.79, 'best_before_date' => '2035-05-31', 'purchased_date' => '2024-08-03']);
book('consume', $lentils, ['amount' => 750, 'allow_subproduct_substitution' => true]);

// Never due by itself, but due 60 days after opening; and an entry with a date all the same.
$syrup = product('Ahornsirup', $pantry, $bottle, [
    'default_best_before_days' => -1, 'default_best_before_days_after_open' => 60,
]);
buy($syrup, 2, ['price' => 6.49, 'purchased_date' => '2024-10-12']);
book('open', $syrup, ['amount' => 1]);
buy($syrup, 1, ['price' => 6.99, 'best_before_date' => '2036-07-31', 'purchased_date' => '2024-12-07']);

echo 'Filled: ', count(request('GET', 'objects/products')), ' products, ',
    count(request('GET', 'objects/stock')), ' stock entries, ',
    count(request('GET', 'objects/stock_log')), " rows in the journal.\n";
