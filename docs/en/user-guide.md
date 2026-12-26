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

### W04 Food – detail

To be written with milestone M1.

### W05 Food – new with barcode lookup

"New product" in the list of products opens one page for everything. It starts in the field "Barcode", where a hand
scanner or the keyboard enters it.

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

To be written with milestone M1.

### W10 Shops and product groups

To be written with milestone M1.

### W27 Print QR labels

A label carries a QR code that stands for the food, and a short text. Scanned on this page, the code finds the food.
"Master data" → "Labels" collects what is to be printed:

1. Fill the print list: search by name, enter a barcode or the code of a label (a hand scanner works anywhere on the
   page), or use "Add by …" for everything of a product group, a storage location or a tag, everything without a barcode
   or everything new since a date.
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
