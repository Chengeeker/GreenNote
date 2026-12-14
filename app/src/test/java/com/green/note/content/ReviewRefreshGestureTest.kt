package com.green.note.content

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi", application = android.app.Application::class)
class ReviewRefreshGestureTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val api = object : ContentApi {
        override suspend fun request(path: String, method: String, query: Map<String, String>,
            body: Map<String, String>?): JSONObject = error("Unexpected network request")
    }

    @Test fun detailListMovesOnlyForAPullAndHoldsTheActualResultBelowItsToolbar() {
        val state = ContentListState(listOf(JSONObject().put("id", "1")))
        var pending by mutableStateOf(true)
        var failed by mutableStateOf(false)
        var requests = 0
        val inset = 52.dp
        compose.setContent {
            MaterialTheme {
                ContentList(api, state, {}, {}, {}, { _, _, _ -> }, {}, {},
                    contentPadding = PaddingValues(top = inset), loadInitially = false,
                    itemContent = { Text("已有评论", Modifier.padding(16.dp)) },
                    refreshInset = inset, refreshPending = pending, refreshFailed = failed,
                    refreshAction = { requests++; pending = requests == 1 })
            }
        }
        val root = compose.onRoot()
        val row = compose.onNodeWithText("已有评论")
        val top = row.getUnclippedBoundsInRoot().top
        compose.onNodeWithText("正在刷新...").assertDoesNotExist()
        root.performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(0, requests); pending = false }
        compose.onNodeWithText("刷新成功").assertDoesNotExist()
        root.performTouchInput { down(center); moveBy(Offset(0f, 36f)) }
        assertTrue(row.getUnclippedBoundsInRoot().top > top)
        root.performTouchInput { advanceEventTime(150); up() }
        assertEquals(top.value, row.getUnclippedBoundsInRoot().top.value, 1f)
        assertEquals(0, requests)

        // ReviewCircularProgress has a draw clock that never idles. Step it explicitly.
        compose.mainClock.autoAdvance = false
        fun step(ms: Long) { compose.mainClock.advanceTimeBy(ms); compose.waitForIdle() }
        fun release() {
            root.performTouchInput { down(center); moveBy(Offset(0f, 240f)) }
            step(240)
            compose.onNodeWithText("释放立即刷新").assertIsDisplayed()
            root.performTouchInput { advanceEventTime(150); up() }
        }
        release()
        step(1150)
        assertEquals(1, requests)
        val progress = compose.onNodeWithText("正在刷新...").assertIsDisplayed()
        assertTrue(progress.getUnclippedBoundsInRoot().top >= inset)
        assertEquals(70f, (row.getUnclippedBoundsInRoot().top - top).value, 1f)
        root.performTouchInput { swipeDown() }
        step(80)
        assertEquals(1, requests)
        compose.runOnUiThread { failed = true; pending = false }
        step(400)
        compose.onNodeWithText("刷新失败").assertIsDisplayed()
        compose.onNodeWithText("刷新成功").assertDoesNotExist()
        compose.runOnUiThread { failed = false }
        step(80)
        compose.onNodeWithText("刷新失败").assertIsDisplayed()
        step(1900)
        assertEquals(top.value, row.getUnclippedBoundsInRoot().top.value, 1f)
        release()
        step(1050)
        assertEquals(2, requests)
        compose.onNodeWithText("刷新成功").assertIsDisplayed()
        compose.onNodeWithText("最后更新于", substring = true).assertIsDisplayed()
        step(2100)
        compose.onNodeWithText("刷新成功").assertDoesNotExist()
        assertEquals(top.value, row.getUnclippedBoundsInRoot().top.value, 1f)
    }
}
