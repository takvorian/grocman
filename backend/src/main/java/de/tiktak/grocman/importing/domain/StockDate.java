package de.tiktak.grocman.importing.domain;

/** The days of a stock entry an import takes over; label {@code server.import.stockDate.<VALUE>}. */
enum StockDate {

    DUE_DATE("best_before_date"),
    PURCHASED_ON("purchased_date"),
    OPENED_ON("opened_date");

    private final String column;

    /** @param column of Grocy's table {@code stock} */
    StockDate(String column) {
        this.column = column;
    }

    String column() {
        return column;
    }

    ImportArgument label() {
        return ImportArgument.key("server.import.stockDate." + name());
    }
}
