# User guide

English | [Deutsch](../de/user-guide.md)

One section per dialog, grouped by topic. The identifiers refer to the specification (`W..` web UI, `A..` Android
app). Each section is written together with the milestone that delivers the dialog.

## Common frame

### W00 Common frame of the web UI

Every page has the navigation on the left and a header at the top with the path to the page, the bell, the choice of
language and the user menu. What is said here holds everywhere; the other sections do not repeat it.

**Navigation.** It shows only what you may open. If you open the address of a page you lack the permission for, it says
"No access". In a window narrower than 1,024 pixels the navigation is behind the button "Open navigation". Stocktaking,
shopping, recipes and the meal plan come in later versions, and so does a search across all pages.

**Language and colour scheme.** The choice of language in the header changes all texts, numbers and dates at once. In the
user menu, which carries your name, you choose the colour scheme: "Light", "Dark" or "System", which follows your device.
Both are stored with your user and apply in other browsers too. "Profile" (W23) and "Sign out" are there as well.

**Lists.** All larger tables behave alike:

- **Sorting.** A click on the head of a column sorts, a second one reverses the direction. Not every column can be
  sorted.
- **Filtering.** Filters and search take effect at once. "Reset filters" appears as soon as something narrows the list.
- **Columns.** "Columns" shows and hides columns. The column that names the entry always stays.
- **Pages.** Below the list are the number of entries, "Entries per page" and the buttons for turning pages.
- **Row menu.** The menu at the end of a row holds what you can do with this entry.
- **"Export CSV"** downloads all entries that match search and filters, from all pages and with the visible columns, at
  most 10,000. If there are more, narrow the list. In German a semicolon separates the cells and numbers have a decimal
  comma, in English it is a comma and a decimal point. Where an export contains more or something else, the section of
  that page says so.
- **What is remembered.** Every user finds sorting, entries per page, columns and filters again at the next visit, but not
  the page number and the search text. Some lists do not remember filters, such as the messages of an import. If you open
  a list through a link with filters of its own, for example from the start page, your remembered filters stay as they
  are.

On a narrow screen the table can be moved sideways; its first column stays in place.

**Forms.** A field is checked when you leave it, and all of them when you save. The error stands at the field.

- **Unsaved changes.** If you leave the page, sign out or close the dialog, GrocMan asks "Discard changes?". "Keep editing"
  leaves everything as it is. When you reload or close the tab, the browser asks. While something is being saved, the page
  changes only when that is finished.
- **Someone else was faster.** If someone has changed the entry since you opened it, your change is not saved, so that
  nothing is overwritten. "Reload" shows the current state; what you entered is lost. Note down first what you still need.
- **The server does not answer.** What you entered stays; try again.

**Questions and notices.** Before deleting, GrocMan asks with the name of the entry. What is in use can usually not be
deleted, only deactivated; the page then says why. Notices that belong to no field stand at the bottom of the window.

**After a booking** the bottom of the window says what was booked, with the button "Undo". It is shown for 10 seconds, and
longer while the mouse pointer or the keyboard focus is on the notice. "Undo" reverses the booking and needs the permission
"Reverse bookings".

- **Keyboard.** Alt+Z leads to the button but does not press it. On a Mac this does not work while you are in a text field.
- **A reason is required.** If your household demands a key for reversals (W22), "Undo" takes the default. If none is set,
  nothing is reversed; reverse the booking in the journal then (W21).
- **Later bookings.** If the same stock has been booked on since, undoing is refused, and the notice names the later
  bookings.
- **No answer.** Press again: it is reversed only once.
- **After "Edit as table"** in the stock overview (W03) "Undo" takes back only locations and dates. Container type, tare
  and note stay as they were saved.

**The bell** is there if you have the permission "View stock". Its number says how many notifications are unread: stock
that is to be chilled, expires soon or has expired, and food below its minimum stock. A click shows the newest 8, the rest is
on the start page (W02). What the bell has shown counts as read. A notification disappears when its reason is gone.

- **"Show in stock"** opens the stock reported, the name opens the food.
- **Deal with it at once.** With the permission "Book stock" a notification has a button. For "To chill" it names the
  location, such as "To Fridge", and moves the whole stock entry there at once, without a dialog. If no target is known,
  or if a transfer requires a key and none is set as the default (W22), nothing is booked at once, and the dialog for a
  transfer opens instead. For expired stock it opens the dialog for spoilage, for stock expiring soon the one for
  consumption. What is below its minimum stock has none yet; it comes with the shopping list.
- **Up to date.** The bell is read again when you change the stock in this tab of the browser, when you return to the
  tab, and otherwise every 5 minutes. So what others book you see only after at most 5 minutes.

Which events are reported in the web UI is decided in the settings; you unsubscribe from single ones in your profile (W23).

**Keyboard.** Every page can be used without a mouse. The first press of the Tab key on a page leads to "Skip to content"
and so past the navigation. Escape closes menus and dialogs. Lists with an order of their own are arranged with the space bar
on the handle of an entry, the arrow keys and the space bar again; Escape cancels.

**Hand scanner.** A scan that GrocMan recognises never presses a button and saves nothing, not even with the Enter at
its end. Recognised is a code of 6 characters or more that the scanner sends fast enough and ends with Enter.

- **Where scans are taken:** in the dialog for the barcodes of a food (W04), when creating a food (W05), on the page
  "Labels" (W27), when choosing the food in the bookings, and in the window of the camera. The cursor does not have to be
  in a field.
- **Everywhere else** all stays as it was: a field the scanner typed into gets its content back, and the bottom of the
  window says "The scanned code was not used: nothing is scanned here at the moment." The notice does not name the code.
  If a booking cannot take a scan just now, for example because it is already filled in, it says so itself.
- **Exceptions.** In password fields, in the barcode field of "Test with barcode" (W23) and in search fields on pages
  that take no scans, a scan works as if typed, with Enter. Where scans are taken, it counts even if the cursor is in
  the search field; the search field gets its content back. While a page or a dialog has a password field to fill in, no
  scan is taken there.
- **When a scan sets something off after all.** There may be at most 50 milliseconds between the characters. A slower
  scanner counts as a person: its Enter can press the button that has the focus. If the cursor is in a text field of an
  ordinary form, the code stays there, and the Enter can save the form. In a text field this also goes for a code of
  fewer than 6 characters, however fast it comes. A scanner that stalls twice within one code can press a button once.
- **What you can do about it.** Set the delay between characters of the scanner to the minimum. Scan only where scans
  are taken, and otherwise leave the cursor in no field. Do not switch off the Enter at the end: without it GrocMan
  recognises no scan.
- **Very fast typing aids.** If two keys come that fast after each other, and right after them Enter or the space bar on
  a button, this one key press is lost. Press it again. If a program types a text snippet of 6 characters or more that
  fast and sends Enter right after it, it counts as a scan (pasting from the clipboard is not affected): the field gets
  its old content back, and the bottom of the window says that the scanned code was not used. Where scans are taken, it
  is taken as a code. Let the snippet end without Enter.

### A00 Common elements of the app

The app for Android has only its framework so far: sign-in, unlocking, a start screen and its settings. Stock, cooking,
shopping, stocktaking, notifications and the scanner follow in later versions.

- **Navigation.** "Start" and "More" are at the bottom, in landscape at the left edge. "More" leads to the "Settings".
  Further entries appear with their functions, and only if you have the permission for them.
- **Language.** German and English are built in; when the server can be reached, its other active languages are added. The
  choice takes effect at once and is stored in your profile. If that fails, it applies on this device only, and the app
  says so. Texts changed on the server (W25) are taken over by the app from there.
- **Colour scheme.** "Like the system", "Light" or "Dark"; the choice applies on this device only.
- **Server.** The settings show which server you are signed in to and as whom. To change the server, sign out.
- **Connection.** The app talks only to your own server. If its certificate comes from a certificate authority of your own,
  install the certificate of that authority on the device; the app then trusts it. Without https it sends everything
  unencrypted.

How to install and update the app is in the [operations guide](operations.md#web-ui-and-app).

## Login and start

### W01 Login

You sign in with "User name" and "Password". Then the page opens that you had asked for, otherwise the start page. The
language can be chosen here already; the browser remembers it.

- **"Stay signed in".** With the check mark you stay signed in in this browser until you have not used GrocMan for 30 days.
  Without it the sign-in ends when you close the browser, at the latest after 12 hours without use. Set the check mark
  only on a device of your own.
- **Wrong input.** The message is the same whether the name or the password was wrong. After 5 failed attempts shortly
  after each other, signing in with this name is locked for 5 minutes; the page says when you can go on. Whoever is signed in
  already stays so.
- **Password forgotten?** Someone with the permission "Manage users" sets a new one for you (W24).
- **The app.** "Download the Android app" loads the app from your server; you do not have to be signed in for that.

**The first password.** A password that someone else has set for you must be replaced when you sign in. Until then GrocMan
shows only the page "Choose a new password". The new password needs at least 8 characters and at most 72 bytes; umlauts and
emojis count as more than one byte. It must be neither your user name nor the current password. Later you change it in your
profile (W23).

### W02 Start

The start page shows what needs attention in the household. What you see depends on your permissions: numbers,
notifications and leftovers need "View stock".

- **Quick access.** At the top right are "Consume", "Purchase" and "Create product". They open the dialog without your
  leaving the start page, and appear only with the permission they need.
- **Tiles.** "Expired", "Expiring soon", "To chill" and "Below minimum stock" with their numbers. A click opens the stock
  overview with this filter (W03).
- **"Notifications".** The same as in the bell (W00), with the same buttons. At first there are 6; "Show all" shows the
  others, at most the newest 100. Opening the start page marks nothing as read; "Mark all as read" does.
- **"Use up leftovers".** What lies in the cooled locations and is due first, 5 entries. If there are more, a link below
  shows everything in cooled locations.
- **"Latest bookings".** The newest 5. "To the journal" leads to all of them (W21) and needs the permission "View journal".

If there is no stock yet, the page names the first steps: create locations, create food, book the first purchase.

The page reads its numbers again when you book in this tab of the browser, when you return to the tab, and otherwise
every 5 minutes; so bookings of others appear with some delay. If that fails, what is there stays, and a note says that
it may be out of date. The shopping list and the meal of the day are added in later versions.

### A01 Login, unlock, start, scan quick actions

**Signing in.** Enter "Server address", "User name" and "Password", the address as you open GrocMan in the browser, such as
`https://grocman.example.org`. If you leave out `https://`, the app adds it. For an address with `http://` it warns you: name
and password then travel unencrypted. Use this only in your own home network. Failed attempts lock the sign-in as on the
web (W01), and a first password must be replaced here too.

The password is not stored. The device gets an access token of its own and keeps it encrypted; you stay signed in until you
sign out or someone revokes the token (W24). In your profile on the web it is listed under the name of the device. If you
lose the phone, revoke it there.

**Unlocking with fingerprint or face.** If the device can do it, the app offers it after signing in. "Not now" skips it;
later you switch it on and off under "More" → "Settings". Without this protection the app opens without asking.

- **When it locks.** "Lock after leaving the app": "Immediately" or after 1, 5 or 15 minutes; 5 is preset.
- **Screen lock.** From Android 11 on, the screen lock of the device works in place of fingerprint or face. On older devices
  you sign in with the password instead.
- **Unlocking does not work?** "Sign in with password instead" signs you out on the device and leads to the sign-in. The
  access token used so far stays valid on the server until you sign in on this device again with the same user. If you
  do not, for example because you give the device away or lose it, revoke the token in your profile on the web.
- **New fingerprint.** When a fingerprint is added on the device or the screen lock is removed, the app asks for the
  password once, for safety.

**Signing out.** "More" → "Settings" → "Sign out" revokes the token on the server. If the server cannot be reached, you are
signed out on the device only; the app names the token, which you then revoke in your profile on the web.

**Start.** So far the start screen only welcomes you. Tiles, scan quick actions and signing in with the QR code of the web
profile come in later versions.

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

Keys say why or for what something happened: a purchase was the weekly shopping, a yoghurt went mouldy. You choose one when
booking, and the journal shows it. A second kind are the tags, coloured marks on food such as "Basic supply" or "Organic".

"Master data" → "Keys" shows the key types on the left. A click on one shows its keys beside it. Everybody may look at them;
changing them needs the permission "Edit keys".

**Key types.** A key type is used for bookings or for food. For bookings you decide which booking types it belongs to; every
booking type has at most one. These are shipped:

| Key type | Used for | Required |
|---|---|---|
| Purchase kind | Purchase | no |
| Consumption reason | Consumption | no |
| Spoilage reason | Spoilage | yes |
| Stocktaking reason | Stocktaking, also corrections | yes |
| Transfer reason | Transfer, Split, Merge, Opening | no |
| State change reason | State change | no |
| Reversal reason | Reversal | no |
| Tags | Food | no |

Transfer reason and State change reason have no keys at first. All of them can be renamed; of these only "Tags" can be
deleted.

- **"New key type".** Only booking types that belong to none yet are offered. Otherwise take the booking type away from the
  other key type first.
- **"A key is required when booking"** works only once the key type has an active key. So create one first.

**Keys.** "New key" creates one, with a name and a colour; the menu of a row edits, deactivates or deletes it. A name exists
only once in a key type; upper and lower case do not count.

- **Default.** The default is chosen beforehand in the bookings. A key type has at most one; none is shipped.
- **Order.** Drag a key by its handle or use the keyboard (W00). The order is saved at once.
- **Delete or deactivate.** The page shows in how many bookings or foods a key occurs. A used one can only be deactivated: it
  is not offered any more but stays where it is.
- **The last active key** of a required key type can be neither deactivated nor deleted, or no booking would be possible any
  more.

### W23 Settings

"Settings" has one tab for each subject. You see only the tabs you may open: "Users & roles" needs the permission "Manage
users", all others "Settings, texts and import". What concerns only yourself is in your profile, see below.

- **General.** "Time zone", "Currency", "First day of the week" and "Default colour scheme". Another currency does not
  convert stored prices. The default language is under "Languages & texts".
- **Stock & shelf life.** How many days ahead stock counts as "expiring soon", separately for best-before and use-by
  dates, and how many days ahead as "to chill"; also the unit and location for new food.
- **Notifications** and **Barcode lookup:** see below.
- **Labels.** The default format and the label formats (W27).
- **Users & roles** (W24), **Languages & texts** (W25) and **Import** (W26).
- **System.** Version, database and server time. "Copy as text" sums them up for a support request; secret details are not
  included. "Show import logs" leads to the logs of the imports.

The tabs for shopping and cooking come in later versions.

**How a page with settings behaves.** Changes take effect only when you press "Save". The deletion of a stored password
or key is excepted, see below.

- **"Reset to default"** takes the shipped value; this too takes effect only after saving.
- **Passwords and keys** are never shown by GrocMan, only "Stored" or "Not stored". "Change" replaces them, "Delete"
  removes them at once, after a question. For the services under "Barcode lookup" the button is called "Remove"; it asks
  nothing and takes effect only with saving. If you change where such a value is sent, such as the mail server, you must
  enter it again: otherwise it would go to a server it was not meant for.
- **Someone else has changed the same.** Nothing is saved. The setting now shows the value of the other person in place
  of your own: enter yours again if it is still to apply. Your other changes stay. Then save again.

**Notifications.** At the top are the mail server and the sender, below them the events. For each one you decide where it is
reported: "Web" is the bell and the start page. "App" has no effect yet, because the app does not show notifications yet, and
"Ingredients without product" reports something only once there are recipes. What to enter for the mail server and when mails
are sent is in the [operations guide](operations.md#mails).

- **Delivery.** The daily mail comes at the time you set, and only when there is something new. "To chill" can be reported at
  once as well.
- **Recipients.** Only those get mails who are chosen here, are active and have an e-mail address. At first nobody is
  chosen.
- **"Send test mail"** sends a mail to your own address and names the reason if that fails.
- **"Preview the daily mail"** shows what the next one to you would say, or why you would get none. Nothing is sent.

Test mail and preview use the saved settings. So save first.

**Barcode lookup.** The services GrocMan asks when you create a food with an unknown barcode (W05), in the order in
which they are asked. If none is active, nothing is sent to the internet. Shipped services can be deactivated but not
deleted; "Add service" creates one of your own. "Test with barcode" asks a service with its saved settings, even if it
is inactive, and shows its answer. The details, also what a service learns, are in the [operations
guide](operations.md#barcode-lookup).

**Your profile.** The user menu at the top right leads to "Profile". It needs no special permission.

- **"Personal data".** Display name and e-mail address.
- **"Language and display".** The same as in the header (W00).
- **"Notifications".** Deselect what you do not want to be told; this applies to bell and mail. "Mails to you" says for each
  event whether mails about it are sent to you, and if not, the first reason.
- **"Password".** A new password signs you out in your other browsers. The app and scripts keep their access.
- **"Access tokens" and "Sign in to the app":** see W24.

### W24 Users and roles

"Settings" → "Users & roles" needs the permission "Manage users". What someone may do is decided by their roles; with several
roles they may do what any of them allows.

**This permission is worth as much as all of them.** Whoever manages users can give themselves any role and set any password.
Give it only to those you trust with the whole installation.

**Creating a user.** "New user" needs a user name, a display name and at least one role. The user name has 3 to 50 characters
and cannot be changed later.

- **"Initial password".** Tell it to the person; they must replace it at the first sign-in (W01).
- **Without a password** you get a technical user, for a script for example. It cannot sign in on the web and works with
  access tokens only. In the list it has "No" under "Web sign-in".

**Changing a user.** A click on the user name opens it.

- **"Set password"** helps when someone has forgotten theirs. It must be replaced at the next sign-in.
- **"Remove password"** makes it a technical user.
- **"Active".** Without the check mark the person cannot sign in any more, and their access tokens are not accepted
  either. Someone who is away only for a while is better deactivated than deleted.
- **"Delete"** is at the top of the page of the user and in the menu of their row. Their access tokens are deleted too,
  so the app and scripts lose their access. What the person has booked stays; in place of their name the journal then
  shows "Deleted user" with a number.
- **What happens at once.** Setting or removing a password and deactivating end all web sessions of the person. With a new
  password, access tokens stay valid: revoke them one by one if the phone or a script is to lose its access too.
- **Your own user.** Before you would sign yourself out, delete yourself or give up the user administration, the page asks.
  Better change your own password in your profile; there you stay signed in.

**The last administrator stays.** GrocMan refuses every change after which there would be no active user with a password and
the role Administrator. Give the role to someone else first.

**Roles.** Four are shipped:

- **Administrator** always has all permissions and cannot be changed.
- **Household** may do everything except edit master data, change settings and manage users.
- **Read only** may look at everything and change nothing.
- **API client** is for scripts: look at things, book stock, edit shopping lists, recipes and the meal plan.

"New role" creates one of your own. The permissions are in a table by area and kind; some belong to areas that only come in
later versions. A change takes effect with the next action of the users. Shipped roles cannot be deleted, your own only when
nobody has them any more.

**Access tokens.** With an access token the app and scripts work without a password. It may do what its user may do. Your own
are in your profile, those of others on the page of the user.

- **"Create token".** Give it a label and, if you like, a last day. Copy it at once: it is shown only this one time, and
  afterwards GrocMan does not know it either.
- **"Revoke"** takes effect at once and cannot be undone.
- **"Last used"** helps to see which one nobody needs any more.
- **Users and roles are changed on the web only.** With an access token they can be looked at at most, and it cannot create
  further access tokens. So a lost token leaves no access behind once it is revoked.

**Signing in to the app with a QR code.** "Show QR code" in your profile creates a code with which the app can sign in
without a password. It works once and for 5 minutes; a new code makes the one before invalid. Show it to nobody: whoever
scans it is signed in as you. The app cannot read it yet, that comes in a later version; until then sign in there with
address and password (A01).

### W25 Languages and texts

You can change every text of the web UI and the app and translate them into further languages. "Settings" → "Languages &
texts" needs the permission "Settings, texts and import" and has two parts: "Texts" and "Languages".

**Changing texts.** The table has a row for each text and a column for each language. Search for a word you see on a page, or
filter by "Surface", "Area", "Missing texts" and "Changed texts".

- **Editing.** The pencil opens the text in the table; "Save" or Ctrl+Enter saves, Escape cancels. Each text is saved on its
  own.
- **Placeholders.** `{0}` stands for something GrocMan fills in, such as a name. Every placeholder must occur in the new
  text; other curly braces are not allowed.
- **Text only.** There is no formatting; what you write appears on the page exactly like that.
- **Resetting.** The arrow at a changed text brings the shipped one back. In a language you have added yourself there is
  no shipped one: there it removes the translation, and the English text applies.
- **If a translation is missing,** the English text applies.
- **Someone else was faster.** You see both texts and choose "Use the current text" or "Keep my text and save again".

In your browser a changed text takes effect at once. Others see it when their texts are loaded the next time, for
example after signing in or when they reload the page.

**Many texts at once.** "Export" downloads all texts of a language as a file, as Properties or JSON; what is missing is empty
in it. "Import" reads such a file of at most 2 MiB again.

- **All or nothing.** If one text of the file is wrong, nothing is taken over, and the page names the wrong ones.
- **Overwritten** is every text of the language that is in the file, also one that someone has just changed. Empty texts are
  skipped, unknown keys ignored.

**Adding a language.**

1. Under "Languages" press "Add language" and enter the code, for example `fr`, and the name.
2. Under "Texts" export the new language, translate the file and import it again. "Translated" in the list of languages
   shows how far you are.

An active language can be chosen by everybody. Take "Active" away until the translation is finished if that is a
nuisance. The default language applies only where no other is known: before sign-in, if the browser has remembered none
and none of its own languages is active here, and in mails to users for whom no language is stored. Whoever signs in
without a stored language keeps that of the sign-in page. "Make default language" in the row menu changes it. English
and the default language always stay active. German and English cannot be deleted. If you delete a language of your own,
all its translations are lost.

**With an update of GrocMan** texts you have changed stay as they are; the others follow the new version, and new texts
are added. Texts that no longer exist in the new version are deleted, changed ones too. Languages of your own therefore
often have gaps after an update: the filter "Missing texts" finds them.

### W26 Import from Grocy (and Cookbook)

"Settings" → "Import" takes over what you have recorded in Grocy. Grocy is only read. What you should do before, what exactly
is taken over and what a second import does is in the [operations guide](operations.md#import-from-grocy); this section
explains the page. The import from Cookbook comes in a later version.

You need the permission "Settings, texts and import" and only this one: whoever imports changes master data and stock even
without the permissions for them.

The page leads through four steps. Each says what it still needs.

**1. Connection.** Enter "Address of Grocy" and "API key of Grocy" and save. "Check connection" says whether GrocMan may read
there, and if not, why; this can take up to 20 seconds. What is saved is what is checked.

- **"What is imported".** "Master data", "Stock" and "Product pictures". Stock and pictures need the products from the
  same or an earlier import. Of the stock only what is there now is taken over: the history of Grocy, that is journal
  and price history, is not imported.
- **"Records imported before".** "Update" gives them the values Grocy has now, "Leave as they are" does not touch them.
  Update also overwrites what you have changed in them in GrocMan: if you have changed the energy value of one stock
  unit of an imported product, for example, it follows Grocy again. If you have entered nutrition values for another
  amount, such as 100 g, they stay, and the log says so.
- **What even "Update" does not change.** Stock you have booked on in GrocMan since the import stays as it is. The log
  names it singly if Grocy has another amount or no longer has it; with the same amount it gives only the number of such
  entries. The note of a stock entry imported before stays as well, and so does a picture you have set or removed in
  GrocMan. The same goes for the kind, abbreviation and decimal places of a unit. Records that GrocMan already had
  before the import are never changed.

**2. Preview.** "Read preview" reads everything from Grocy and shows what an import would do. Nothing is changed. This
can take a few minutes.

- **Numbers.** For every kind of record, how many would be created or changed, how many are the same already and how many are
  left out.
- **"Hints"** say what is not taken over, or differently. Read the warnings before you start.
- **"Questions"** are about what Grocy does not know: whether a location is cooled; of a unit its kind, abbreviation,
  decimal places and plural; whether 1 of one unit really is the same amount as 1 of another; and where the stock is
  whose location no longer exists in Grocy. Usually the field already holds a proposal; it applies if you do not change
  it. "Answers still needed" counts what you still have to fill in.
- **Answers stay.** If you read the preview again, your answers are still there. A later import proposes them again, with
  the note "Your answer from an earlier import."

If you change the connection or the choice, the preview is out of date and must be read again.

**Preview and import can differ.** Some things are refused by GrocMan only during the import. What depends on them is
still counted by the preview: if a parent product is refused, its child may have been counted as changed. Reasons that
are known when the preview is read, such as a missing stock unit, are among its "Hints". What was refused only during
the import is in the log alone. What the log says is what counts.

**Take care if GrocMan already has stock.** The first import of the stock adds the stock of Grocy to the stock that is
already in GrocMan. If you entered the same supplies by hand before, they are there twice afterwards. The preview warns
of this under "Hints" and gives the number of products concerned. The import cannot be undone, so settle this before you
start.

**3. Import.** "Start import" asks once more and names the numbers. An import cannot be undone. It goes on on the server
when you leave the page; when you come back, the page shows the progress. Only one runs at a time. If the start gets no
answer, the page looks whether the import has begun. If it cannot tell, it says so; check the logs then before you start
again.

**4. Log.** What the import did, with warnings and errors. Filter the messages by importance and kind of record. "All import
logs", also through "Settings" → "System", lists all imports so far with their messages.

**After the first import of the stock** the bell reports everything that is true of this stock: expired, expiring soon,
to chill, below minimum stock. That can be many reports at once; they are not suppressed. The daily mail contains them
too, but only for the users chosen as recipients (W23); at first that is nobody. Bookings of an import cannot be
reversed and do not count in the sums of the journal.

**If stock in Grocy cannot be read.** If a product has a row in Grocy with an unreadable value or an amount below 0, GrocMan
does not know what happened to the rest of the stock of this product. Entries that Grocy no longer has then stay in GrocMan
instead of counting as used up. The log says it once for each product: "Not all of the stock of this product in Grocy can be
read." A part may then be counted twice; check it, correct the row in Grocy and import again. Two cases are not protected by
this:

- If not even the product a new row belongs to can be read, only the row is reported.
- If a row is left out for a known reason, for example because a conversion is missing, stock of the same product that has
  vanished still counts as used up.
