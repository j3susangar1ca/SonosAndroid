package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.components.YouTubeSearchResultRow
import com.example.data.repository.YouTubeVideoInfo
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class GreetingScreenshotTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun greeting_screenshot() {
    val mockVideo = YouTubeVideoInfo(
        videoId = "dQw4w9WgXcQ",
        title = "Plastic Love (Official Remaster)",
        author = "Mariya Takeuchi",
        durationSeconds = 295,
        thumbnailUrl = "https://img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg"
    )

    composeTestRule.setContent { 
        MyApplicationTheme { 
            YouTubeSearchResultRow(
                video = mockVideo,
                onEnqueue = {},
                onPlayNow = {}
            ) 
        } 
    }

    composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/youtube_result_row.png")
  }
}
