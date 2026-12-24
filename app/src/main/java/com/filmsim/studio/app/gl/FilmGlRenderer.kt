package com.filmsim.studio.app.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import com.example.R

object FallbackSceneGenerator {

    fun loadOrCreate(context: Context): Bitmap {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = runCatching {
            BitmapFactory.decodeResource(
                context.resources,
                R.drawable.img_sample_film_scene_1797883708106,
                opts
            )
        }.getOrNull()
        if (decoded != null) return decoded
        return createProceduralMountainSunset(1280, 960)
    }

    fun createProceduralMountainSunset(width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paint.shader = LinearGradient(
            0f, 0f, 0f, height * 0.62f,
            intArrayOf(0xFF14305A.toInt(), 0xFF3E6C9E.toInt(), 0xFFE68A5C.toInt(), 0xFFFFD599.toInt()),
            floatArrayOf(0f, 0.38f, 0.76f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height * 0.62f, paint)

        paint.shader = RadialGradient(
            width * 0.65f, height * 0.48f, width * 0.35f,
            intArrayOf(0xFFFFF3D4.toInt(), 0x99FFB46A.toInt(), 0x00FF7733),
            floatArrayOf(0f, 0.35f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(width * 0.65f, height * 0.48f, width * 0.35f, paint)
        paint.shader = null

        val farPeak = Path().apply {
            moveTo(0f, height * 0.62f)
            lineTo(width * 0.28f, height * 0.38f)
            lineTo(width * 0.50f, height * 0.54f)
            lineTo(width * 0.76f, height * 0.30f)
            lineTo(width.toFloat(), height * 0.58f)
            lineTo(width.toFloat(), height * 0.65f)
            lineTo(0f, height * 0.65f)
            close()
        }
        paint.color = 0xFF2C4263.toInt()
        canvas.drawPath(farPeak, paint)

        val midRidge = Path().apply {
            moveTo(0f, height * 0.64f)
            lineTo(width * 0.18f, height * 0.50f)
            lineTo(width * 0.42f, height * 0.60f)
            lineTo(width * 0.85f, height * 0.48f)
            lineTo(width.toFloat(), height * 0.58f)
            lineTo(width.toFloat(), height * 0.68f)
            lineTo(0f, height * 0.68f)
            close()
        }
        paint.color = 0xFF1F4B3B.toInt()
        canvas.drawPath(midRidge, paint)

        paint.shader = LinearGradient(
            0f, height * 0.62f, 0f, height.toFloat(),
            intArrayOf(0xFFDF9B6E.toInt(), 0xFF28486B.toInt(), 0xFF101C2B.toInt()),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, height * 0.62f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null

        return bmp
    }
}
