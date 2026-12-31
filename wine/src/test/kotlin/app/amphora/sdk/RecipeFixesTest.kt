package app.amphora.sdk

import app.amphora.sdk.engine.Recipe
import app.amphora.sdk.internal.AmphoraJson
import app.amphora.sdk.settings.SettingsCatalog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecipeFixesTest {
    /** A value its setting refuses is dropped without a word when the game starts. */
    @Test
    fun everyFixValueIsOneItsSettingTakes() {
        val recipe = AmphoraJson.decodeFromString(Recipe.serializer(), File("src/main/assets/amphora/recipe.json").readText())
        for (fix in recipe.fixes) {
            for ((id, value) in fix.values) {
                val spec = SettingsCatalog[id]
                assertEquals("unknown setting $id", id, spec?.id)
                assertNull("$id=$value for ${fix.match}", spec!!.type.validate(value))
            }
        }
    }
}
