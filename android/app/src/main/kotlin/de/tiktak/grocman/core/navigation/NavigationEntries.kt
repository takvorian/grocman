package de.tiktak.grocman.core.navigation

import androidx.annotation.DrawableRes
import de.tiktak.grocman.R
import de.tiktak.grocman.core.i18n.TextKey
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.security.Permission

/** One entry of the app's navigation: text key, icon, permission needed to see it (A00.2, A00.3, A00.8). */
sealed interface NavigationEntry {
    val label: TextKey

    @get:DrawableRes
    val icon: Int

    /** `null` when every signed-in user may see the entry. */
    val requiredPermission: Permission?
}

/**
 * The bottom navigation (A00.2), in this order: Start · Cooking · Stock · Shopping · More. An entry is shown only when
 * a feature fills it ([AppFeature]) and the user holds the permission (A00.8, Q-SEC-7).
 */
enum class TopLevelDestination(
    override val label: TextKey,
    @param:DrawableRes override val icon: Int,
    override val requiredPermission: Permission?,
) : NavigationEntry {
    START(TextKeys.ANDROID_NAV_START, R.drawable.ic_home, null),
    COOKING(TextKeys.ANDROID_NAV_COOKING, R.drawable.ic_skillet, Permission.MEALPLAN_WRITE),
    STOCK(TextKeys.ANDROID_NAV_STOCK, R.drawable.ic_kitchen, Permission.STOCK_READ),
    SHOPPING(TextKeys.ANDROID_NAV_SHOPPING, R.drawable.ic_shopping_cart, Permission.SHOPPING_READ),
    MORE(TextKeys.ANDROID_NAV_MORE, R.drawable.ic_more_horiz, null),
}

/** The entries under "More" (A00.2): Stocktaking, Create food, Notifications, Settings. */
enum class MoreEntry(
    override val label: TextKey,
    @param:DrawableRes override val icon: Int,
    override val requiredPermission: Permission?,
) : NavigationEntry {
    INVENTORY(TextKeys.ANDROID_MORE_INVENTORY, R.drawable.ic_inventory, Permission.INVENTORY_READ),
    CREATE_FOOD(TextKeys.ANDROID_MORE_CREATE_FOOD, R.drawable.ic_add_circle, Permission.MASTERDATA_WRITE),
    NOTIFICATIONS(TextKeys.ANDROID_MORE_NOTIFICATIONS, R.drawable.ic_notifications, Permission.STOCK_READ),
    SETTINGS(TextKeys.ANDROID_MORE_SETTINGS, R.drawable.ic_settings, null),
}
