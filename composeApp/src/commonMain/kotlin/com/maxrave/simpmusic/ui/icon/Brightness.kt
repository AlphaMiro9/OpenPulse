package com.maxrave.simpmusic.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

@Suppress("CheckReturnValue")
val SimpIcons.Brightness: ImageVector
  get() {
    if (_Brightness != null) {
      return _Brightness!!
    }
    _Brightness =
      ImageVector.Builder(
          name = "Brightness",
          defaultWidth = 24.dp,
          defaultHeight = 24.dp,
          viewportWidth = 24f,
          viewportHeight = 24f,
        )
        .apply {
          path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.Companion.NonZero,
          ) {
            moveTo(8.46f, 15.54f)
            quadTo(7f, 14.08f, 7f, 12f)
            reflectiveQuadToRelative(1.46f, -3.54f)
            quadTo(9.93f, 7f, 12f, 7f)
            reflectiveQuadToRelative(3.54f, 1.46f)
            quadTo(17f, 9.93f, 17f, 12f)
            reflectiveQuadToRelative(-1.46f, 3.54f)
            quadTo(14.08f, 17f, 12f, 17f)
            reflectiveQuadToRelative(-3.54f, -1.46f)
            close()
            moveTo(2f, 13f)
            quadToRelative(-0.42f, 0f, -0.71f, -0.29f)
            reflectiveQuadTo(1f, 12f)
            quadToRelative(0f, -0.42f, 0.29f, -0.71f)
            reflectiveQuadTo(2f, 11f)
            horizontalLineToRelative(2f)
            quadToRelative(0.43f, 0f, 0.71f, 0.29f)
            reflectiveQuadTo(5f, 12f)
            quadToRelative(0f, 0.43f, -0.29f, 0.71f)
            reflectiveQuadTo(4f, 13f)
            horizontalLineTo(2f)
            close()
            moveToRelative(18f, 0f)
            quadToRelative(-0.42f, 0f, -0.71f, -0.29f)
            reflectiveQuadTo(19f, 12f)
            quadToRelative(0f, -0.42f, 0.29f, -0.71f)
            reflectiveQuadTo(20f, 11f)
            horizontalLineToRelative(2f)
            quadToRelative(0.43f, 0f, 0.71f, 0.29f)
            reflectiveQuadTo(23f, 12f)
            quadToRelative(0f, 0.43f, -0.29f, 0.71f)
            reflectiveQuadTo(22f, 13f)
            horizontalLineToRelative(-2f)
            close()
            moveTo(11.29f, 4.71f)
            quadTo(11f, 4.43f, 11f, 4f)
            verticalLineToRelative(-2f)
            quadToRelative(0f, -0.42f, 0.29f, -0.71f)
            reflectiveQuadTo(12f, 1f)
            quadToRelative(0.43f, 0f, 0.71f, 0.29f)
            reflectiveQuadTo(13f, 2f)
            verticalLineToRelative(2f)
            quadToRelative(0f, 0.43f, -0.29f, 0.71f)
            reflectiveQuadTo(12f, 5f)
            quadToRelative(-0.42f, 0f, -0.71f, -0.29f)
            close()
            moveToRelative(0f, 18f)
            quadTo(11f, 22.43f, 11f, 22f)
            verticalLineToRelative(-2f)
            quadToRelative(0f, -0.42f, 0.29f, -0.71f)
            reflectiveQuadTo(12f, 19f)
            quadToRelative(0.43f, 0f, 0.71f, 0.29f)
            reflectiveQuadTo(13f, 20f)
            verticalLineToRelative(2f)
            quadToRelative(0f, 0.43f, -0.29f, 0.71f)
            reflectiveQuadTo(12f, 23f)
            quadToRelative(-0.42f, 0f, -0.71f, -0.29f)
            close()
            moveTo(5.65f, 7.05f)
            lineToRelative(-1.07f, -1.05f)
            quadToRelative(-0.3f, -0.28f, -0.29f, -0.7f)
            reflectiveQuadToRelative(0.29f, -0.72f)
            quadToRelative(0.3f, -0.3f, 0.73f, -0.3f)
            reflectiveQuadToRelative(0.7f, 0.3f)
            lineToRelative(1.05f, 1.08f)
            quadToRelative(0.28f, 0.3f, 0.28f, 0.7f)
            reflectiveQuadToRelative(-0.28f, 0.7f)
            quadToRelative(-0.28f, 0.3f, -0.69f, 0.29f)
            reflectiveQuadTo(5.65f, 7.05f)
            close()
            moveToRelative(12.35f, 12.38f)
            lineToRelative(-1.05f, -1.07f)
            quadToRelative(-0.28f, -0.3f, -0.28f, -0.71f)
            reflectiveQuadToRelative(0.28f, -0.69f)
            quadToRelative(0.28f, -0.3f, 0.69f, -0.29f)
            reflectiveQuadTo(18.35f, 16.95f)
            lineToRelative(1.08f, 1.05f)
            quadToRelative(0.3f, 0.28f, 0.29f, 0.7f)
            reflectiveQuadTo(19.43f, 19.43f)
            quadToRelative(-0.3f, 0.3f, -0.72f, 0.3f)
            reflectiveQuadToRelative(-0.7f, -0.3f)
            close()
            moveToRelative(-1.05f, -12.37f)
            quadToRelative(-0.3f, -0.28f, -0.29f, -0.69f)
            reflectiveQuadTo(16.95f, 5.65f)
            lineToRelative(1.05f, -1.07f)
            quadToRelative(0.28f, -0.3f, 0.7f, -0.29f)
            reflectiveQuadToRelative(0.73f, 0.29f)
            quadToRelative(0.3f, 0.3f, 0.3f, 0.73f)
            reflectiveQuadToRelative(-0.3f, 0.7f)
            lineToRelative(-1.07f, 1.05f)
            quadToRelative(-0.3f, 0.28f, -0.7f, 0.28f)
            reflectiveQuadToRelative(-0.7f, -0.28f)
            close()
            moveTo(4.58f, 19.43f)
            quadToRelative(-0.3f, -0.3f, -0.3f, -0.72f)
            reflectiveQuadToRelative(0.3f, -0.7f)
            lineToRelative(1.08f, -1.05f)
            quadToRelative(0.3f, -0.28f, 0.71f, -0.28f)
            reflectiveQuadToRelative(0.69f, 0.28f)
            quadToRelative(0.3f, 0.28f, 0.29f, 0.69f)
            reflectiveQuadTo(7.05f, 18.35f)
            lineToRelative(-1.05f, 1.08f)
            quadToRelative(-0.28f, 0.3f, -0.7f, 0.29f)
            reflectiveQuadTo(4.58f, 19.43f)
            close()
          }
        }
        .buildSimpIcon()
    return _Brightness!!
  }

private var _Brightness: ImageVector? = null
