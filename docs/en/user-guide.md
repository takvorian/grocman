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
- **Another barcode.** What the search filled in belongs to its barcode, and so do the content of the package and the
  choice of the picture: change or clear the barcode, and they go from the page. What you entered elsewhere stays. Put
  the barcode right again, and they come back.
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

To be written with milestone M1.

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
