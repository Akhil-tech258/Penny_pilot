package com.privacyexpense.tracker.ui.theme

import com.privacyexpense.tracker.R
import com.privacyexpense.tracker.data.model.Category
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryIconMapperTest {

    @Test
    fun `maps default iconKeys to expected vector drawables`() {
        assertEquals(R.drawable.ic_cat_food, CategoryIconMapper.iconResFor("fork.knife"))
        assertEquals(R.drawable.ic_cat_groceries, CategoryIconMapper.iconResFor("cart"))
        assertEquals(R.drawable.ic_cat_clothes, CategoryIconMapper.iconResFor("tshirt"))
        assertEquals(R.drawable.ic_cat_travel, CategoryIconMapper.iconResFor("airplane"))
        assertEquals(R.drawable.ic_cat_college, CategoryIconMapper.iconResFor("graduationcap"))
        assertEquals(R.drawable.ic_cat_others, CategoryIconMapper.iconResFor("sparkles"))
    }

    @Test
    fun `maps custom unknown category to default fallback drawable`() {
        assertEquals(R.drawable.ic_cat_default, CategoryIconMapper.iconResFor("custom.unknown", "Subscriptions"))
    }

    @Test
    fun `selectNotificationCategories picks up to 4 enabled notification categories plus Others`() {
        val categories = listOf(
            Category(id = 1, name = "Food", iconKey = "fork.knife", isEnabled = true, isNotificationEnabled = true),
            Category(id = 2, name = "Groceries", iconKey = "cart", isEnabled = true, isNotificationEnabled = false),
            Category(id = 3, name = "Clothes", iconKey = "tshirt", isEnabled = true, isNotificationEnabled = true),
            Category(id = 4, name = "Travel", iconKey = "airplane", isEnabled = true, isNotificationEnabled = true),
            Category(id = 5, name = "College", iconKey = "graduationcap", isEnabled = true, isNotificationEnabled = true),
            Category(id = 6, name = "Pets", iconKey = "🐶", isEnabled = true, isNotificationEnabled = true),
            Category(id = 7, name = "Others", iconKey = "sparkles", isEnabled = true, isNotificationEnabled = true)
        )

        val selected = CategoryIconMapper.selectNotificationCategories(categories)
        assertEquals(5, selected.size)
        assertEquals(listOf("Food", "Clothes", "Travel", "College", "Others"), selected.map { it.name })
    }
}
