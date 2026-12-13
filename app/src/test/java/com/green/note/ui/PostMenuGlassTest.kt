package com.green.note.ui

import com.green.note.settings.AppPreferences
import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalMaterial3Api::class)
class PostMenuGlassTest {
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java)
    @get:Rule val compose = AndroidComposeTestRule(TestRule { test, _ -> test }) { activity.get() }
    @After fun cleanup() { activity.pause().stop().destroy() }

    private fun checkWindow(label: String, sheet: Boolean) {
        val row = compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
        val bounds = row.boundsInRoot
        val window = (row.root as ViewRootForTest).view
        assertNotSame(compose.activity.window.decorView, window.rootView)
        val node = android.graphics.RenderNode("post-menu").apply { setPosition(0, 0, window.width, window.height) }
        compose.runOnUiThread { window.draw(node.beginRecording()); node.endRecording() }
        val hardware = android.graphics.HardwareRenderer::class.java.getDeclaredMethod(
            "createHardwareBitmap", android.graphics.RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
        ).invoke(null, node, window.width, window.height) as Bitmap
        val image = hardware.copy(Bitmap.Config.ARGB_8888, false)
        hardware.recycle()
        node.discardDisplayList()
        try {
            if (sheet) {
                assertTrue("Menu must be at bottom: $bounds", bounds.center.y > image.height / 2)
                val scrim = image.getPixel(image.width / 2, image.height / 4)
                assertTrue("Glass leaked above the sheet", Color.alpha(scrim) < 180)
            }
            var count = 0
            for (y in bounds.top.toInt() until bounds.bottom.toInt()) {
                for (x in bounds.left.toInt() until bounds.right.toInt()) {
                    val pixel = image.getPixel(x, y)
                    if (Color.alpha(pixel) > 200 && Color.green(pixel) > 145) count++
                }
            }
            assertTrue("Menu text clipped in its own window: $count", count > 25)
        } finally { image.recycle() }
    }

    @Test fun sheetPaintsRowsAndReceiveTouchesAcrossStyleChanges() = verifyMenu(sheet = true)
    @Test fun listPopupUsesPageOnlyWhileVisibleAndReopensWithBothStyles() = verifyMenu(sheet = false)

    private fun verifyMenu(sheet: Boolean) {
        activity.setup()
        var visible by mutableStateOf(false)
        var style by mutableIntStateOf(1)
        lateinit var page: GlassBackdropState
        var taps = 0
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val preferences = AppPreferences(
                    floatingNavBar = false, liquidGlassNavBar = style != 0, translucentNavigationGlass = style == 1,
                )
                fun close() { visible = false }
                fun choose() { taps++; close() }
                CompositionLocalProvider(LocalAppPreferences provides preferences) {
                    GlassBackdropHost(Modifier.fillMaxSize(), content = {
                        val source = checkNotNull(LocalGlassBackdrop.current)
                        SideEffect { page = source }
                        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF18365C))) {
                            if (!sheet) Box(Modifier.align(androidx.compose.ui.Alignment.TopEnd).size(48.dp)) {
                                ReviewPopupMenu(visible, ::close) {
                                    ReviewPopupMenuItem(text = { Text("Copy text") }, onClick = ::choose)
                                    ReviewPopupMenuItem(text = { Text("Copy link") }, onClick = ::close)
                                }
                            }
                        }
                    }, overlay = {
                        if (visible && sheet) PostMenuSheet(::close,
                            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        ) {
                            Text("Copy text", Modifier.fillMaxWidth().clickable { choose() }.padding(16.dp))
                            Text("Copy link", Modifier.fillMaxWidth().padding(16.dp))
                        }
                    })
                }
            }
        }
        for (mode in listOf(1, 2, 0)) {
            compose.runOnIdle { assertEquals(0, page.menuReaders); style = mode; visible = true }
            checkWindow("Copy text", sheet)
            compose.runOnIdle { assertEquals(if (mode == 0) 0 else 1, page.menuReaders) }
            if (sheet && mode == 1) {
                compose.onNode(isDialog()).performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, height / 4f)) }
                compose.onNode(isDialog()).assertDoesNotExist()
                compose.runOnIdle { assertEquals(0, page.menuReaders); visible = true }
                checkWindow("Copy link", true)
            }
            compose.onNodeWithText("Copy text").performTouchInput { click() }
            compose.onNodeWithText("Copy text").assertDoesNotExist()
            compose.runOnIdle { assertEquals(0, page.menuReaders) }
        }
        assertEquals(3, taps)
    }
}
