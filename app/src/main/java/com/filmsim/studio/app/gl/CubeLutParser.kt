package com.filmsim.studio.app.gl

import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

data class CubeLutData(
    val title: String,
    val size: Int,
    val domainMin: FloatArray,
    val domainMax: FloatArray,
    val rgbaBuffer: ByteBuffer
)

object CubeLutParser {

    fun parse(file: File): Result<CubeLutData> =
        UniversalLutParser.parseFile(file).map { it.lutData }

    fun parse(inputStream: InputStream, fallbackTitle: String = "Custom LUT"): Result<CubeLutData> =
        runCatching {
            val bytes = inputStream.readBytes()
            UniversalLutParser.parseBytes(bytes, "$fallbackTitle.cube").getOrThrow().lutData
        }
}
