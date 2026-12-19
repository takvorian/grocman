package de.tiktak.grocman.i18n.persistence;

import de.tiktak.grocman.i18n.domain.Language;
import de.tiktak.grocman.i18n.domain.TextCount;
import de.tiktak.grocman.i18n.domain.TextRow;
import de.tiktak.grocman.i18n.domain.UiText;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UiTextRepository extends JpaRepository<UiText, Long> {

    /** Every text with its language, in one query (start-up sync, maintenance list). */
    @Query("select t from UiText t join fetch t.language")
    List<UiText> findAllWithLanguage();

    /** The texts of some keys in all languages, with their language. */
    @Query("select t from UiText t join fetch t.language where t.textKey in :keys")
    List<UiText> findByKeysWithLanguage(@Param("keys") Collection<String> keys);

    /** The texts of one language. */
    @Query("select t from UiText t join fetch t.language where t.language = :language")
    List<UiText> findByLanguageWithLanguage(@Param("language") Language language);

    /** The keys that have an English text: all keys there are. */
    @Query("select t.textKey from UiText t where t.language.code = :fallback")
    List<String> findKeysOf(@Param("fallback") String fallbackCode);

    /** Key, language and text of the active languages and the fallback (the resolver snapshot). */
    @Query("select new de.tiktak.grocman.i18n.domain.TextRow(t.textKey, l.code, t.content) from UiText t "
            + "join t.language l where l.active = true or l.code = :fallback")
    List<TextRow> findDeliverableRows(@Param("fallback") String fallbackCode);

    /** Number of texts per language (progress, W25.3). */
    @Query("select new de.tiktak.grocman.i18n.domain.TextCount(l.code, count(t)) from UiText t join t.language l "
            + "group by l.code")
    List<TextCount> countByLanguage();

    /**
     * Deletes the texts of a language that is deleted itself (W25.3). A bulk delete: the texts depend on the language,
     * whose version the caller has checked, and are removed with it.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from UiText t where t.language = :language")
    int deleteByLanguage(@Param("language") Language language);
}
