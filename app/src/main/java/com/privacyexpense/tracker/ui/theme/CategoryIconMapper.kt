package com.privacyexpense.tracker.ui.theme

import androidx.annotation.DrawableRes
import com.privacyexpense.tracker.R
import com.privacyexpense.tracker.data.model.Category

object CategoryIconMapper {

    @DrawableRes
    fun iconResFor(iconKey: String, categoryName: String = ""): Int {
        val key = iconKey.trim().lowercase()
        val name = categoryName.trim().lowercase()
        return when {
            key in setOf("fork.knife", "food", "utensils", "restaurant", "🍴", "🍕", "🍔", "🍽️") -> R.drawable.ic_cat_food
            key in setOf("cart", "groceries", "shopping_cart", "🛒", "🛍️") -> R.drawable.ic_cat_groceries
            key in setOf("tshirt", "clothes", "shirt", "👕", "👗") -> R.drawable.ic_cat_clothes
            key in setOf("airplane", "travel", "flight", "✈️", "🚗", "🚕", "🚆") -> R.drawable.ic_cat_travel
            key in setOf("graduationcap", "college", "school", "🎓", "📚") -> R.drawable.ic_cat_college
            key in setOf("sparkles", "others", "other", "✨") -> R.drawable.ic_cat_others
            name == "food" -> R.drawable.ic_cat_food
            name == "groceries" -> R.drawable.ic_cat_groceries
            name == "clothes" -> R.drawable.ic_cat_clothes
            name == "travel" -> R.drawable.ic_cat_travel
            name == "college" -> R.drawable.ic_cat_college
            name == "others" -> R.drawable.ic_cat_others
            else -> R.drawable.ic_cat_default
        }
    }

    /**
     * Returns up to 4 enabled, notification-enabled non-Others categories plus "Others".
     */
    fun selectNotificationCategories(categories: List<Category>): List<Category> {
        val primary = categories
            .filter { it.isEnabled && it.isNotificationEnabled && !it.name.equals("Others", ignoreCase = true) }
            .take(4)
        val others = categories.firstOrNull {
            it.isEnabled && it.isNotificationEnabled && it.name.equals("Others", ignoreCase = true)
        } ?: categories.firstOrNull {
            it.isEnabled && it.name.equals("Others", ignoreCase = true)
        }
        return if (others != null) primary + others else primary
    }
}
