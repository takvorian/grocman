package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** FM-IMP-3: the descriptions of Grocy become plain text. */
class HtmlTextTest {

    private static void requireText(String html, String text) {
        assertThat(HtmlText.plain(html)).as(html).isEqualTo(text);
    }

    @Test // FM-IMP-3
    void paragraphsBreaksAndItems_becomeLines() {
        requireText("<p>Zieht <b>8 Minuten</b>.</p><ul><li>Rand & Etikett aufheben</li></ul>",
                "Zieht 8 Minuten.\nRand & Etikett aufheben");
        requireText("a<br>b<BR/>c<br />d", "a\nb\nc\nd");
        requireText("<ol>\r\n  <li>one\r\n  more</li>\n<li></li><li> two </li></ol><p><br></p><h2>End</h2>",
                "one more\ntwo\nEnd");
        requireText("<table><tr><td>1</td><td>2</td></tr><tr><th>3</th></tr></table>", "1 2\n3");
        requireText("<p>4<sup>th</sup> <a href=\"https://example.org/?a>b\">page</a></p>", "4th page");
    }

    @Test // FM-IMP-3: a text that is no HTML stays as it was typed
    void textWithoutTags_keepsItsLines() {
        requireText("one\n  two\n\nthree", "one\n  two\n\nthree");
        requireText("a < b and c > d &amp; <3", "a < b and c > d & <3");
        requireText("5 <b", "5 <b");
        requireText("", "");
    }

    @Test // FM-IMP-3: decoded once, and never HTML again
    void characterReferences_areDecodedOnce() {
        requireText("<p>&lt;b&gt;&amp;lt;&quot;&apos;&#39;&auml;&euro;&#x1F955;&#128512;</p>",
                "<b>&lt;\"''ä€\uD83E\uDD55\uD83D\uDE00");
        requireText("<p>&#38;lt; &unknown; & &;</p>", "&lt; &unknown; & &;");
        requireText("a&nbsp;b&#160;c\u00A0d", "a b c d");
        requireText("<i>&nbsp;x&nbsp;</i>", "x");
        requireText("&#0;&#xD800;&#1114112;", "\uFFFD\uFFFD\uFFFD");
    }

    @Test // FM-IMP-3
    void whatIsNoText_isDropped() {
        requireText("a<script>alert('<p>x</p>')</script>b<STYLE type=x>p{}</style >c", "abc");
        requireText("a<script src=x>never ends <p>b</p>", "a");
        requireText("a<!-- <p>x</p> -->b<!DOCTYPE html><?php echo 1 ?>c<!-- open <p>d</p>", "abc");
        requireText("<img src=x onerror=\"alert('>')\">a<img src='data:image/png;base64,"
                + "A".repeat(20_000) + "'>b", "ab");
    }

    @Test // FM-IMP-3
    void brokenTags_loseNoText() {
        requireText("<p>one<b>two<p>three", "onetwo\nthree");
        requireText("<a href=\"x>text</a> more", "text more");
        requireText("<p>x</p> <unfinished", "x\n<unfinished");
        requireText("</p></div>a</li>", "a");
    }

    @Test // FM-IMP-3: no text makes the import stand still
    void nastyInput_isReadInTime() {
        Assertions.assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            HtmlText.plain("<a \"".repeat(20_000) + ">");
            HtmlText.plain("<".repeat(200_000) + ">");
            HtmlText.plain("<script>".repeat(20_000));
            HtmlText.plain("&#".repeat(200_000));
        });
    }

    @Test // FM-IMP-3: anybody can write such a description; the time grows with its length, not with its square
    void endTagsWithoutEnd_takeNoTime() {
        String html = "a<script>" + "</script".repeat(300_000 / "</script".length());
        Assertions.assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            requireText(html, "a");
            requireText(html + ">b", "ab");
        });
    }
}
