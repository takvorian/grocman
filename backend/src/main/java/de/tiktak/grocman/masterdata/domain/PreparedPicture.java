package de.tiktak.grocman.masterdata.domain;

/**
 * A picture ready to be stored: checked, scaled and written anew by {@link PictureImages}. Only
 * {@link ProductPictureService#prepare} makes one, so nothing unchecked can be stored as a product picture.
 */
public final class PreparedPicture {

    private final String fileName;
    private final byte[] content;

    PreparedPicture(String fileName, byte[] content) {
        this.fileName = fileName;
        this.content = content.clone();
    }

    String fileName() {
        return fileName;
    }

    byte[] content() {
        return content.clone();
    }
}
