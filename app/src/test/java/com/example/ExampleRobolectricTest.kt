package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.geogebra.data.ConstructionSerializer
import com.example.geogebra.engine.CommandParser
import com.example.geogebra.engine.GeoKernel
import com.example.geogebra.model.AppPreferences
import com.example.geogebra.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("AFS Math Lab", appName)
    }

    @Test
    fun `autosave session round-trip and atomic disk persistence`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ConstructionSerializer.clearAutosave(context)
        assertNull(ConstructionSerializer.loadAutosave(context))

        val prefs = AppPreferences()
        val r1 = CommandParser.executeInput("f(x) = x^2 - 4", emptyList(), prefs, 1, Vec2(0.0, 0.0), -10.0, 10.0)
        val r2 = CommandParser.executeInput("A = (2, 0)", r1.newObjects, prefs, 2, Vec2(0.0, 0.0), -10.0, 10.0)
        val objs = GeoKernel.evaluateAll(r1.newObjects + r2.newObjects, prefs, -10.0, 10.0)

        val session = ConstructionSerializer.AutosaveSession(
            objects = objs,
            viewCenter = Vec2(1.5, -2.25),
            scaleX = 72.0,
            scaleY = 72.0,
            currentFileName = "parabola_work.ggb",
            spreadsheetCells = mapOf("A1" to "3", "B1" to "=A1*2"),
            inputBarHistory = listOf("f(x) = x^2 - 4", "A = (2, 0)"),
            algebraPaneFraction = 0.31f,
            companionPaneFraction = 0.40f,
            navStepVisible = 2,
            savedAtEpochMs = 1765000000000L
        )
        val json = ConstructionSerializer.serializeAutosaveSession(session)
        assertTrue(ConstructionSerializer.saveAutosaveAtomic(context, json))

        val rawLoaded = ConstructionSerializer.loadAutosave(context)
        assertNotNull(rawLoaded)

        val restored = ConstructionSerializer.deserializeAutosaveSession(rawLoaded!!)
        assertNotNull(restored)
        assertEquals(2, restored!!.objects.size)
        assertEquals(1.5, restored.viewCenter.x, 1e-6)
        assertEquals(-2.25, restored.viewCenter.y, 1e-6)
        assertEquals(72.0, restored.scaleX, 1e-6)
        assertEquals("parabola_work.ggb", restored.currentFileName)
        assertEquals(mapOf("A1" to "3", "B1" to "=A1*2"), restored.spreadsheetCells)
        assertEquals(listOf("f(x) = x^2 - 4", "A = (2, 0)"), restored.inputBarHistory)
        assertEquals(0.31f, restored.algebraPaneFraction, 1e-3f)
        assertEquals(0.40f, restored.companionPaneFraction, 1e-3f)
        assertEquals(2, restored.navStepVisible)
        assertEquals(1765000000000L, restored.savedAtEpochMs)

        ConstructionSerializer.clearAutosave(context)
        assertNull(ConstructionSerializer.loadAutosave(context))
    }
}
