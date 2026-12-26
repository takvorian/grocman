# User guide

English | [Deutsch](../de/user-guide.md)

One section per dialog, grouped by topic. The identifiers refer to the specification (`W..` web UI, `A..` Android
app). Each section is written together with the milestone that delivers the dialog.

## Common frame

### W00 Common frame of the web UI

To be written with milestone M0.

### A00 Common elements of the app

To be written with milestone M0.

## Login and start

### W01 Login

To be written with milestone M0.

### W02 Start

To be written with milestone M2.

### A01 Login, unlock, start, scan quick actions

To be written with milestone M0 (scan quick actions: M8).

## Stock

### W03 Stock overview

To be written with milestone M2.

### W19 Dialogs consume, spoil, open

To be written with milestone M2.

### W20 Dialogs move, split, mix, change state

To be written with milestone M2.

### W21 Stock journal

To be written with milestone M2.

### A05 Open and move

To be written with milestone M8.

### A06 Consume and spoil

To be written with milestone M8.

## Master data

### Scanning with the camera

"Scan with camera" reads a code with the camera of your device. The button stands beside the barcode field when you add
a barcode to a food or create a new food, and beside the search on the page of the labels. Press it, allow the camera if
your browser asks, and hold the code in front of it so that all of it is in the picture. The code is read by itself, the
window closes, and the page goes on exactly as after a scan with a hand scanner.

- **Codes:** EAN-13, EAN-8, UPC-A, Code 128, ITF-14 and QR codes. A code that does not fit the place, such as your own
  label where a barcode is asked for, is named, and the camera goes on. The short UPC-E is not read by the camera; type
  its number or use a hand scanner.
- **Several cameras:** the one facing away from you is used first; choose another one below the picture.
- **Compare with the package:** the camera is built to read nothing rather than a wrong code. A damaged, scratched or
  partly covered code can still be misread, so compare what was read with the package.
- **Not read?** Hold the code straight, not at a slant, so close that it fills a good part of the picture, with the light
  areas on both sides of the bars in view. Codes with low bars and small ITF codes must be held closer still; codes
  with very low bars may not be read at all. Codes on crinkled packaging are often not read; smoothing the bag helps. Of
  the ITF codes on outer packages only those with 14 digits and a right check digit count.
- **Off again:** the camera is on only while the window is open. It stops while its tab is hidden and starts again when
  you return. The picture never leaves your browser.
- **No button?** Browsers allow the camera only on pages opened through HTTPS or on the same machine through
  `localhost`. The operations guide says what your administrator can do. If there is no picture, the window says why and
  what helps.

### W04 Food – detail

The page of a food shows its name, its tags and, in tabs, everything that belongs to it. The number beside a tab says
how many entries it has. "Copy" opens a new food with the same master data, without picture, conversions, barcodes,
state changes, prices, stock and label text; where data came from a barcode service, that is recorded for the copy too.
If that fails, the page says so and offers to try again; it cannot be made up for once the original has been deleted.

- **Master data.** All fields and the picture. If data or picture came from a barcode service, a small block at the end
  names the service, the day and the licence, with links to their pages.
- **Units & conversions.** What a unit of this food holds, for example 1 package = 500 g; more on this below.
- **Barcodes.** The barcodes of this food and what is in their packages; more on this below.
- **State changes.** What an action such as freezing or thawing makes of this food (see W09). "Add state change" creates
  one; the menu of a row edits it, copies it to other foods ("Also for …") or deletes it. An inactive food gets no new
  ones.
- **Prices.** What the food cost, when and where; more on this below.
- **QR code.** The code that stands for this food, the short text for its label and a preview on the default format. Click
  the pencil to change the text: the preview follows as you type and says when the text is shortened. Without a text the
  label shows the name. "Print label" puts one label on your print list and opens "Print QR labels" (W27). While a
  changed text is not saved, the button is blocked, because a label always shows the saved text. If the server's answer
  does not arrive, the tab says that the label may or may not have been added: look at the print list first.

The label text is saved on its own: what you have entered in the master data and not saved yet stays. If someone else has
changed the label text meanwhile, you choose between their text and yours.

**Units & conversions.** The first table lists the conversions of this food, for example "1 piece = 60 g". "New
conversion" creates one: choose the two units and say how many of the second make up one of the first. It applies to this
food and the foods below it, in both directions. The menu of a row edits or deletes it. Further down, for reading only,
stand the conversions inherited from the parent food, if there is one, and the global ones that apply to every food,
such as 1 kg = 1,000 g; links lead to where they are changed.

- **Which one applies.** The more specific one wins: first the conversion of the barcode in question, then that of the
  food, then that of the parent food, and last the global one. If the global conversions say that a package holds 500 g
  and this food says 400 g, 400 g counts here. Conversions are chained: from "1 package = 500 g" and "1 kg = 1,000 g"
  follows how many packages make a kilogram.
- **Rows with a barcode.** They follow from the content of that barcode and are only shown here. Click the barcode to get
  to it, and change its content there.
- **Test a conversion.** Enter an amount and two units, and "Convert" shows the result and the calculation step by step,
  with the level each conversion comes from. If you mean the package of one particular barcode, choose it too. Nothing is
  changed. If there is no conversion, "Create conversion" opens a new one with both units filled in.

**Barcodes.** The table shows each barcode with its content, the conversion that follows from it, or why there is none,
the store, the last price and a note. A food can have several barcodes, for example for packages of different sizes.

- **Adding one.** "Add barcode" opens the dialog. Type the barcode, or scan it with a hand scanner: it may be scanned
  wherever the focus is, and the next scan replaces it. When you press Enter or leave the field, and after every scan, the
  page looks whether one of your foods already has the barcode. Barcode services are not asked here; they are when you
  create a food (W05). Enter in a field never saves.
- **"This barcode belongs to …".** A barcode belongs to one food only. The dialog names the food that has it, and a link
  leads there. To move the barcode, delete it there first. Upper and lower case make no difference, and a
  barcode of 12 digits is the same one with one or two zeros in front. The code of a printed QR label is not a barcode
  and is refused.
- **Content.** Amount and unit say what one package with this barcode holds; give both or neither. If the food has a
  purchase unit such as "package", the content becomes the conversion "1 package = content". It belongs to this barcode:
  it changes with the content, is deleted with the barcode and does not apply to other packages. Without a purchase unit
  this works only if the stock unit itself is a package unit, such as a can or a jar.
- **When the content cannot be converted.** If the food has no purchase unit and the content cannot be converted into its
  stock unit, a note below the table says so and leads to the purchase unit and to the conversions.
- **Store, last price, note.** All three are optional. The price is that of one package.

The menu of a row edits or deletes a barcode. Changes in both tabs need the permission to change master data; without it
they can be viewed, and conversions can be tested.

**Prices.** The tab "Prices" shows what a food cost, when and where: a chart with one line per store, the key figures
beside it and every price recorded in the table below. The table contains everything the chart shows; while it is
searched or filtered, the page says so and offers to show all prices again.

- **Period:** 6 months, 1 year, everything, or days of your own with "From … to". Which one is chosen at first is set
  in the settings under shopping. If a period has no prices, the page offers those of all periods.
- **Prices per:** the unit the prices are converted to, at first the stock unit. If any price shown, also an excluded
  one, is below €0.10 in it, for example per gram or millilitre, the page chooses kilogram or litre by itself, because
  prices this small are rounded; your own choice always wins. Per kilogram or litre, packages of all sizes compare
  best. If the product has no conversion into the chosen unit, the page says so. Single prices that cannot be converted
  are missing in the chart and do not count; the table shows them with the unit they were recorded in.
- **Store:** the chart, the key figures and the table for one store alone.
- **Chart:** each store has its own colour, marker and kind of line, named in the legend. A ring around a marker
  means a special offer, a cross an excluded price. Pointing at a marker shows the price in full.
- **Key figures:** the last, lowest, highest and mean price and the change from the first to the last price of the
  period. The change in money is rounded, so €0.00 can stand beside a percentage that is not 0.

**What "per package" means.** If a food was bought in packages of different sizes, the price per package is not simply
what was paid. The package meant is the one the product describes in its units, and every other package is converted to
it: if a package holds 500 g and you paid €2.40 for 1,000 g, the price per package is €1.20. If the product does not say
what its package holds, each price stays the one of the package you bought, and packages of different sizes do not
compare. Then choose a weight or a volume instead.

**Recording a price.** "Record price" asks for the date, which must not be in the future, the store, the price of the
whole package and what the package held. If you choose a barcode of the product, the content of its package is filled in
as amount and unit; both can be changed. Prices are entered without deposit. Special offers can be marked, and a
note can be added.

**Correcting, deleting, excluding.** The menu of a row corrects or deletes a price that was entered by hand. Prices from
other sources can only be excluded. "Exclude as outlier" suits a price that would distort the picture, such as a typing
error: it stays visible but no longer counts, neither for the key figures nor for the lines. "Include again" takes this
back.

A cooked dish has no prices; its tab says so. Changes need the permission to change master data; without it the
prices can be viewed.

### W05 Food – new with barcode lookup

"New product" in the list of products opens one page for everything. It starts in the field "Barcode", where a hand
scanner, the keyboard or the camera enters it.

- **Barcode.** A scan searches at once; after typing, press Enter or "Search". Your own products come first: if the
  barcode belongs to one of them, the page leads there and creates no second one. Otherwise the active barcode services
  are asked, and the page says what each of them answered. The search can be stopped at any time. It only fills in
  fields you have not filled in yourself; each of them is marked "From the barcode search" and can be changed. If one of
  your products has a similar name, the barcode can be added to it instead.
- **Another barcode.** What the search filled in belongs to its barcode, and so does the choice of the picture: change or
  clear the barcode, and they go from the page. What you entered elsewhere stays, except content and nutrition values,
  which belong to the barcode. Put the barcode right again, and everything comes back as it was.
- **Without a barcode.** Leave the field empty and go on with the name.
- **Master data.** The page shows the most important fields, "Show all fields" the others. Locations and shelf life come
  from the active food created last in the same group (dishes do not count), or else from the settings. What you enter
  always wins, then the search, then the last product, then the settings. The nutrition values found are folded away;
  please compare them with the package.
- **Package size and picture.** Amount and unit say what is in the package with this barcode. Together with the purchase
  unit they become a conversion for this barcode only; the page shows it before you save. The picture of the service is
  copied to your own server when you save. Until then you can see it only on the page of the service.
- **Save.** "Save" opens the new product. "Save & next" (Ctrl + Enter) empties the page for the next barcode. Enter in a
  field never saves.

A barcode scanned while you are still entering a product is not lost: it is shown at the top and searched for after
"Save & next". A scan that is no barcode, such as one of your own labels, is refused at once. If a picture or the source
of the data cannot be taken over, the product is saved all the same, and the page says what is missing and offers to try
again; if your session ended just then, it does so once you have signed in again in the same tab. If the server does not
answer a save, simply save again: the page first asks whether the product was created. If it was, and you have changed
something since, the page says that these changes are not saved and leads to the product.

### W06 Food – bulk editing

"Edit many" in the list of products opens a table in which many products are changed at once. It needs the permission
to change master data.

**Columns.** Every field of the master data has a column: general fields, tags, short label text, quantities, storage,
shelf life and nutrition values. "Column set" shows the columns of one topic or all of them; "Columns" shows and hides
single ones. A choice of your own can be kept with "Save as set" under a name and deleted again. The page remembers
the columns, the order, the filters and the page size for each user.

**Keyboard and mouse.**

- The arrow keys move from cell to cell; the first click goes to a cell, a second one edits it.
- Typing replaces the content, F2 amends it, Delete empties the cell. In "Description", Alt+Enter breaks the line.
- Enter keeps the input and goes down, Tab goes to the next cell that can be changed, Escape drops the input.
- Space switches between "Yes" and "No" and opens a list of choices. Where several can be chosen, Space adds and
  removes.
- In a list of choices, typing narrows the list. What the text names exactly comes first, for example "g" for the
  gram; Enter and Tab take the marked entry. Clicking elsewhere takes an entry only if its name is typed in full,
  otherwise the cell keeps its value.
- Ctrl+Z or "Undo" takes back the last step, a pasted range or a field set for a selection as a whole.
- Escape and then Tab leaves the table.

**Copying and pasting.** Ctrl+C copies the content of one cell. Ctrl+V pastes a range copied from a spreadsheet,
starting at the current cell. Numbers are read in the language of the user interface: in English with a decimal point,
in German with a decimal comma. Groups, units, locations and other choices are named by their name, units also by
their abbreviation, several tags separated by commas; a tag whose name itself contains a comma, a semicolon or a
quotation mark is copied in quotation marks. Pasted cells are judged together, by what all of them make of the
products. The line above the table says how many cells were pasted, lay outside the table or could not be changed.
What cannot be read stays in its cell as it was pasted and is marked as an error.

**One field for many products.** Select rows in the first column, with the Shift key a range of them, or all rows on
this page. Then choose the field and the new value above the table and press "Apply to selection". Tags can be added,
removed or replaced. The selection holds only on the page shown and ends when you turn it. A value that is not valid
is refused at its field and set nowhere. If the change also empties other cells, the line above the table says how
many, even if their columns are hidden.

**Cells that cannot be changed** are hatched and say why:

- the days of the shelf life while the product never expires;
- the days for chilling while no chilling is chosen;
- the minimum stock and the setting for opened packages while the stock is not tracked;
- the parent product while the product is itself the parent of others, because there is only one level.

A value that is no longer possible after a change is emptied with it, for example the days when "Never expires"
becomes "Yes". Undoing the change brings it back.

**Saving.** Changed cells are marked and counted; they stay open while you search, sort or turn the page, and "Show
changed only" lists their products. "Save" sends all of them together: either everything is saved or nothing. If
something is wrong, a list above the table names the cells, and each entry leads to its cell. The server checks in
several steps, so a correction can bring up further cells. Implausible nutrition values are saved, but named
afterwards. At most 500 products can be saved together. With more, the page asks first and saves the first 500; the
others stay open until you save again, and if a later step is refused, the earlier ones stay saved.

**If someone else has changed the same products,** nothing is saved. The table then shows their current state with
your changes on top. Every value of others that saving would replace is listed with that value: take the other value,
or save again. The list also names values that a change of yours empties, for example days that someone else has
entered while you set "Never expires" to "Yes"; to keep those, take back your own change. A cell stays listed until it
shows the value of the other user or is saved, even if you undo a step or enter something else. As long as there are
such cells, "Save" asks first and says how many they are. What counts is the value the cell showed when you began
your entry: a value you had already seen, or taken over, is replaced without a question. That also holds if the table
reads the product again while you are typing. An entry that others have saved as well is done: it is no open change any
more, and does not come back if they change the value again. If a save gets no answer and a cell does not have your
value afterwards, nobody can tell why: the list says that the answer was lost and what the value is now, and "Save" asks
in this case as well.

The table can also be read again while you are in it, for example after a search. The cell you are in, an entry you are
typing and the selected rows stay with their products, wherever these stand then. If the product is no longer on the
page, no cell is chosen until you go to one, and an entry you had not confirmed is not taken over; the line above the
table says what it was.

The other way round, a value of someone else can rule out an entry of yours, for example days that you have entered
while they set "Never expires" to "Yes". Such an entry is not sent. It is listed with what you had entered and the
value that rules it out, also after a later save, until you dismiss it. If you change the other value back, your entry
is an open change again.

The changes to a product that was deleted meanwhile can only
be dropped. If the current state cannot be read, the page says so and offers "Try again"; your changes stay.

**Export as CSV.** "Export CSV" downloads the products that the search and the filters of the table find, on all pages
and in the order of the table, at most 2,000. The file has every field, whichever columns are shown. It has only what
is saved; the dialog says so if there are open changes. In English the cells are separated by commas and numbers have
a decimal point, in German by semicolons with a decimal comma. Both files can be imported in either language.

**Import from CSV.** Save or discard open changes first; the import does not start before that, and nothing is lost.

1. "Import CSV", choose the file (at most 10 MiB and 2,000 products), "Check file". Nothing is changed yet.
2. The preview says how many products would be new, changed or unchanged and how many rows are refused. It names every
   changed field with its old and new value. Refused rows come first, with the cell and the reason. "Show rows" shows
   one kind of rows alone. Hints on implausible nutrition values refuse nothing.
3. "Import" takes the whole file or nothing: as long as one row is refused, nothing can be imported. Correct the file,
   save it and choose it again in the same dialog, also under the same name; "Check file" then reads the new content.

A row changes the product with its number in the column `id`, or without a number the one with its name; otherwise it
creates a product. A column missing from the file leaves its field unchanged, an empty cell clears it. If somebody
changes products between the preview and "Import", the page shows the new preview first and imports nothing until you
press "Import" again. If the answer of the server gets lost, the page reads the products again and says what it knows.
"Cancel" ends a running check. A running import cannot be cancelled: leaving the page waits for it, and the next page
says how it ended.

**Print labels.** "Print labels" puts one label for each selected product on your print list and opens the page for
printing. Products that are already on the list get one more. Labels show only what is saved: with open changes, the
page asks and saves all of them first. If one of the products cannot be added, it is named and none is added.

**Leaving.** "Discard changes", leaving the page, signing out and closing the tab ask first while changes are open
or entries that were ruled out are still listed.

### W07 Units and conversions

To be written with milestone M1.

### W08 Storage locations and container types

To be written with milestone M1.

### W09 Actions, states, state changes

"Master data" → "Actions & states" has three lists: the states (fresh food has none), the actions, and the state changes.
A state change says what an action makes of one food: from which state (or fresh) to which one, the due date afterwards,
where the food goes, and how the amount changes.

- **Due date afterwards.** "Unchanged", a number of days after the action, or that number of days but never later than
  the food was due before.
- **Target location.** Empty: the food stays where it is.
- **Amount factor.** The amount after the action per amount before: 0.9 means that a tenth is lost, 1 that nothing
  changes.
- **Find.** Search by food, and filter by food, action and state. The page remembers sorting and filters.
- **Edit.** Click a state change to see and edit it beside the list. A food has only one state change for the same
  action and the same state before it; a second one is refused at the field.
- **Also for …** copies a state change to several foods at once. The dialog shows the values it copies. If someone else
  changes them before you confirm, nothing is copied: the dialog shows the current values, and you confirm again. The
  search narrows the list, and "Select all shown" and "Deselect all shown" act on the foods it shows. Foods that already
  have one for this action and state are named and cannot be chosen, so nothing is overwritten; with many of them, "Show
  all that already have one" unfolds the complete list. Either all chosen foods get it or none.

The same state changes are on the page of each food, in the tab "State changes". The lists of states and actions show how
often each is used; one in use can be deactivated, but not deleted. Changing needs the permission "Edit master data".

### W10 Shops and product groups

To be written with milestone M1.

### W27 Print QR labels

A label carries a QR code that stands for the food, and a short text. Scanned on this page, the code finds the food.
"Master data" → "Labels" collects what is to be printed:

1. Fill the print list: search by name, enter a barcode or the code of a label (a hand scanner works anywhere on the
   page, the camera through its button), or use "Add by …" for everything of a product group, a storage location or a
   tag, everything without a barcode or everything new since a date.
2. Check the label text and the number of labels. The label text is saved with the food; without one, the name is
   printed. Changing it needs the permission "Edit master data".
3. Choose the format. If the sheet was used in part, click its first free label in the preview.
4. "Create PDF" opens the PDF in a new tab. Print it at 100 % (actual size), without fitting it to the page.

The list stays until you empty it; after creating the PDF you are asked. If it is changed in another tab at the same
time, nothing is overwritten: the page says so and shows the current state.

"Manage formats", and the tab "Labels" of the settings, hold the label formats: size of the sheet, margins, columns and
rows, gaps, size of label, code and font. To set up labels you have bought, copy a format that is similar, print its test
page (frames only) on plain paper, hold it against the labels and correct the margins. The tab also sets the default
format.

### A02 Create food (barcode and assistant)

To be written with milestone M8.

## Inventory

### W11 Inventory

To be written with milestone M4.

### A07 Inventory with tare weight

To be written with milestone M4.

## Shopping

### W12 Shopping list

To be written with milestone M5.

### W13 Book a purchase

To be written with milestone M5.

### A08 Shopping

To be written with milestone M5.

## Recipes

### W14 Recipe library

To be written with milestone M6.

### W15 Edit recipe

To be written with milestone M6.

### W16 Recipe import and open ingredient assignments

To be written with milestone M6.

## Meal plan and cooking

### W17 Meal plan

To be written with milestone M7.

### W18 Cooking

To be written with milestone M7.

### A03 Cooking – selection, ingredients, step, timer

To be written with milestone M7.

### A04 Cooking – step completion, note, timer notification, recipe completion

To be written with milestone M7.

## Administration

### W22 Keys

To be written with milestone M0.

### W23 Settings

To be written with milestone M0.

### W24 Users and roles

To be written with milestone M0.

### W25 Languages and texts

To be written with milestone M0.

### W26 Import from Grocy (and Cookbook)

To be written with milestone M3 (Cookbook: M6).
