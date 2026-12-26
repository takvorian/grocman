package de.tiktak.grocman.masterdata.domain;

/** What an uploaded picture becomes ({@link PictureImages}): how large it is stored, and in which format. */
public enum PictureUse {

    /** A store logo (FM-L-2): always PNG, lossless for the flat colours and text of logos. */
    LOGO(256, false),
    /** A product picture (FM-P-9): JPEG, a fraction of the size of a PNG photo; PNG when it has transparency. */
    PRODUCT(1024, true);

    private final int maxEdge;
    private final boolean photo;

    PictureUse(int maxEdge, boolean photo) {
        this.maxEdge = maxEdge;
        this.photo = photo;
    }

    /** Longest edge as stored, in pixels. */
    public int maxEdge() {
        return maxEdge;
    }

    /** Whether opaque pictures are stored as JPEG. */
    boolean isPhoto() {
        return photo;
    }
}
