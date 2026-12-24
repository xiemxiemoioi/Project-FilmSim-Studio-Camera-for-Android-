package com.filmsim.studio.app.data

object FilmPresets {

    val coreNinePresets: List<FilmPreset> = listOf(
        // 1. PROVIA: Balanced faithful reproduction
        FilmPreset(
            id = "provia",
            name = "PROVIA",
            shortLabel = "STD",
            category = LutCategory.FUJIFILM,
            taglineKey = "provia",
            accentHex = 0xFF3E8EF7,
            isCoreNine = true,
            shaderParams = FilmShaderParams(
                contrast = 1.05f,
                saturation = 1.04f,
                shadowLift = 0.01f,
                highlightRolloff = 0.12f,
                colorChrome = 0.06f,
                grain = 0.02f,
                vignette = 0.05f,
                matrixR = 1.01f,
                matrixG = 1.00f,
                matrixB = 1.01f
            )
        ),
        // 2. VELVIA: Vivid landscape punch
        FilmPreset(
            id = "velvia",
            name = "VELVIA",
            shortLabel = "V",
            category = LutCategory.FUJIFILM,
            taglineKey = "velvia",
            accentHex = 0xFFE63946,
            isCoreNine = true,
            shaderParams = FilmShaderParams(
                contrast = 1.18f,
                saturation = 1.32f,
                shadowLift = 0.0f,
                highlightRolloff = 0.14f,
                colorChrome = 0.35f,
                grain = 0.03f,
                halation = 0.05f,
                vignette = 0.10f,
                redHueShift = 0.02f,
                redSatBoost = 0.16f,
                greenSatBoost = 0.24f,
                blueSatBoost = 0.22f,
                matrixR = 1.05f,
                matrixG = 1.01f,
                matrixB = 1.02f
            )
        ),
        // 3. ASTIA: Soft contrast, smooth skin tones
        FilmPreset(
            id = "astia",
            name = "ASTIA",
            shortLabel = "S",
            category = LutCategory.FUJIFILM,
            taglineKey = "astia",
            accentHex = 0xFFF4A261,
            isCoreNine = true,
            shaderParams = FilmShaderParams(
                contrast = 0.98f,
                saturation = 1.08f,
                shadowLift = 0.03f,
                highlightRolloff = 0.22f,
                colorChrome = 0.08f,
                grain = 0.025f,
                vignette = 0.05f,
                orangeSatBoost = 0.10f,
                highlightTintR = 1.0f,
                highlightTintG = 0.96f,
                highlightTintB = 0.93f,
                highlightTintMix = 0.06f,
                matrixR = 1.03f,
                matrixG = 1.00f,
                matrixB = 0.99f
            )
        ),
        // 4. CLASSIC CHROME: Muted documentary, cyan blues, cool shadow #0E1B21, brick reds
        FilmPreset(
            id = "classic_chrome",
            name = "CLASSIC CHROME",
            shortLabel = "CC",
            category = LutCategory.FUJIFILM,
            taglineKey = "classic_chrome",
            accentHex = 0xFF457B9D,
            isCoreNine = true,
            shaderParams = FilmShaderParams(
                contrast = 1.14f,
                saturation = 0.80f,
                shadowLift = 0.02f,
                highlightRolloff = 0.20f,
                colorChrome = 0.22f,
                grain = 0.05f,
                vignette = 0.12f,
                shadowTintR = 0.055f,  // #0E1B21
                shadowTintG = 0.106f,
                shadowTintB = 0.129f,
                shadowTintMix = 0.14f,
                redHueShift = -0.025f,
                redSatBoost = -0.10f,
                blueHueShift = -0.06f,
                blueSatBoost = -0.14f,
                blueLumShift = -0.12f,
                matrixR = 1.01f,
                matrixG = 0.99f,
                matrixB = 0.97f
            )
        ),
        // 5. CLASSIC NEG.: High-contrast analog negative, teal shadow #0B2624, warm highlight #FFE2BA, mossy green
        FilmPreset(
            id = "classic_neg",
            name = "CLASSIC NEG.",
            shortLabel = "NC",
            category = LutCategory.FUJIFILM,
            taglineKey = "classic_neg",
            accentHex = 0xFF2A9D8F,
            isCoreNine = true,
            shaderParams = FilmShaderParams(
                contrast = 1.24f,
                saturation = 0.94f,
                shadowLift = 0.02f,
                highlightRolloff = 0.18f,
                colorChrome = 0.28f,
                grain = 0.08f,
                halation = 0.08f,
                vignette = 0.14f,
                shadowTintR = 0.043f, // #0B2624
                shadowTintG = 0.149f,
                shadowTintB = 0.141f,
                shadowTintMix = 0.15f,
                highlightTintR = 1.000f, // #FFE2BA
                highlightTintG = 0.886f,
                highlightTintB = 0.729f,
                highlightTintMix = 0.10f,
                greenHueShift = -0.07f,
                greenSatBoost = -0.12f,
                redHueShift = 0.03f,
                matrixR = 1.04f,
                matrixG = 0.99f,
                matrixB = 0.95f
            )
        ),
        // 6. NOSTALGIC NEG.: Warm vintage amber #F8CFA0, lifted warm brown shadows
        FilmPreset(
            id = "nostalgic_neg",
            name = "NOSTALGIC NEG.",
            shortLabel = "NN",
            category = LutCategory.FUJIFILM,
            taglineKey = "nostalgic_neg",
            accentHex = 0xFFE9B44C,
            isCoreNine = true,
            shaderParams = FilmShaderParams(
                contrast = 0.96f,
                saturation = 0.95f,
                shadowLift = 0.06f,
                highlightRolloff = 0.24f,
                colorChrome = 0.14f,
                grain = 0.06f,
                halation = 0.10f,
                vignette = 0.12f,
                shadowTintR = 0.14f,
                shadowTintG = 0.09f,
                shadowTintB = 0.05f,
                shadowTintMix = 0.14f,
                highlightTintR = 0.973f, // #F8CFA0
                highlightTintG = 0.812f,
                highlightTintB = 0.627f,
                highlightTintMix = 0.18f,
                orangeSatBoost = 0.12f,
                blueHueShift = -0.04f,
                matrixR = 1.06f,
                matrixG = 1.01f,
                matrixB = 0.91f
            )
        ),
        // 7. ETERNA: Flat cinema stock, soft teal, lifted shadow, soft highlight rolloff
        FilmPreset(
            id = "eterna",
            name = "ETERNA",
            shortLabel = "E",
            category = LutCategory.FUJIFILM,
            taglineKey = "eterna",
            accentHex = 0xFF56B4D3,
            isCoreNine = true,
            shaderParams = FilmShaderParams(
                contrast = 0.84f,
                saturation = 0.76f,
                shadowLift = 0.09f,
                highlightRolloff = 0.30f,
                colorChrome = 0.05f,
                grain = 0.05f,
                vignette = 0.08f,
                shadowTintR = 0.06f,
                shadowTintG = 0.13f,
                shadowTintB = 0.15f,
                shadowTintMix = 0.12f,
                highlightTintR = 0.96f,
                highlightTintG = 0.98f,
                highlightTintB = 0.96f,
                highlightTintMix = 0.05f,
                matrixR = 0.97f,
                matrixG = 1.01f,
                matrixB = 1.03f
            )
        ),
        // 8. ACROS: Rich deep monochrome (0.28R + 0.62G + 0.10B) + organic grain
        FilmPreset(
            id = "acros",
            name = "ACROS",
            shortLabel = "AC",
            category = LutCategory.FUJIFILM,
            taglineKey = "acros",
            accentHex = 0xFFD9DCE0,
            isCoreNine = true,
            shaderParams = FilmShaderParams(
                contrast = 1.20f,
                saturation = 0.0f,
                shadowLift = 0.015f,
                highlightRolloff = 0.18f,
                grain = 0.12f,
                vignette = 0.15f,
                monochrome = 1.0f
            )
        ),
        // 9. SEPIA: Warm archival monochrome (#1C130C -> #7A5C43 -> #F4E6CE)
        FilmPreset(
            id = "sepia",
            name = "SEPIA",
            shortLabel = "SP",
            category = LutCategory.FUJIFILM,
            taglineKey = "sepia",
            accentHex = 0xFFA97B50,
            isCoreNine = true,
            shaderParams = FilmShaderParams(
                contrast = 1.04f,
                saturation = 0.0f,
                shadowLift = 0.04f,
                highlightRolloff = 0.18f,
                grain = 0.07f,
                vignette = 0.18f,
                monochrome = 1.0f,
                sepiaAmount = 1.0f
            )
        )
    )

    val studioExtraPresets: List<FilmPreset> = listOf(
        // Leica M presets
        FilmPreset(
            id = "leica_chrome",
            name = "Leica M Chrome",
            shortLabel = "LM",
            category = LutCategory.LEICA_M,
            taglineKey = "leica_chrome",
            accentHex = 0xFFE61938,
            shaderParams = FilmShaderParams(
                contrast = 1.22f,
                saturation = 0.88f,
                shadowLift = 0.01f,
                highlightRolloff = 0.22f,
                colorChrome = 0.30f,
                grain = 0.045f,
                vignette = 0.20f,
                shadowTintR = 0.05f,
                shadowTintG = 0.06f,
                shadowTintB = 0.09f,
                shadowTintMix = 0.10f,
                redSatBoost = 0.12f,
                blueLumShift = -0.10f,
                matrixR = 1.03f,
                matrixG = 0.99f,
                matrixB = 0.97f
            )
        ),
        FilmPreset(
            id = "leica_monochrom",
            name = "Leica M Monochrom",
            shortLabel = "MM",
            category = LutCategory.LEICA_M,
            taglineKey = "leica_mono",
            accentHex = 0xFFB0B5BC,
            shaderParams = FilmShaderParams(
                contrast = 1.28f,
                saturation = 0.0f,
                shadowLift = 0.0f,
                highlightRolloff = 0.24f,
                grain = 0.09f,
                vignette = 0.22f,
                monochrome = 1.0f
            )
        ),
        // Hassel X presets
        FilmPreset(
            id = "hassel_natural",
            name = "Hassel X Natural",
            shortLabel = "HN",
            category = LutCategory.HASSEL_X,
            taglineKey = "hassel_natural",
            accentHex = 0xFF7FA6C9,
            shaderParams = FilmShaderParams(
                contrast = 1.06f,
                saturation = 1.02f,
                shadowLift = 0.025f,
                highlightRolloff = 0.28f,
                colorChrome = 0.14f,
                grain = 0.02f,
                vignette = 0.08f,
                orangeSatBoost = 0.05f,
                greenHueShift = -0.02f,
                matrixR = 1.00f,
                matrixG = 1.01f,
                matrixB = 1.00f
            )
        ),
        FilmPreset(
            id = "hassel_x_vivid",
            name = "Hassel X Studio",
            shortLabel = "HX",
            category = LutCategory.HASSEL_X,
            taglineKey = "hassel_studio",
            accentHex = 0xFFD99B52,
            shaderParams = FilmShaderParams(
                contrast = 1.12f,
                saturation = 1.14f,
                shadowLift = 0.02f,
                highlightRolloff = 0.25f,
                colorChrome = 0.20f,
                grain = 0.025f,
                vignette = 0.10f,
                highlightTintR = 1.0f,
                highlightTintG = 0.96f,
                highlightTintB = 0.90f,
                highlightTintMix = 0.08f
            )
        ),
        // Kodak & SoraLight presets
        FilmPreset(
            id = "kodak_portra_400",
            name = "Kodak Portra 400",
            shortLabel = "P400",
            category = LutCategory.KODAK,
            taglineKey = "portra_400",
            accentHex = 0xFFEBB866,
            shaderParams = FilmShaderParams(
                contrast = 0.96f,
                saturation = 0.98f,
                shadowLift = 0.05f,
                highlightRolloff = 0.26f,
                colorChrome = 0.10f,
                grain = 0.065f,
                halation = 0.06f,
                vignette = 0.08f,
                shadowTintR = 0.10f,
                shadowTintG = 0.09f,
                shadowTintB = 0.07f,
                shadowTintMix = 0.09f,
                highlightTintR = 1.0f,
                highlightTintG = 0.93f,
                highlightTintB = 0.84f,
                highlightTintMix = 0.12f,
                orangeSatBoost = 0.10f,
                matrixR = 1.04f,
                matrixG = 1.01f,
                matrixB = 0.95f
            )
        ),
        FilmPreset(
            id = "kodak_gold_200",
            name = "Kodak Gold 200",
            shortLabel = "G200",
            category = LutCategory.KODAK,
            taglineKey = "gold_200",
            accentHex = 0xFFF2C14E,
            shaderParams = FilmShaderParams(
                contrast = 1.10f,
                saturation = 1.12f,
                shadowLift = 0.03f,
                highlightRolloff = 0.20f,
                colorChrome = 0.16f,
                grain = 0.075f,
                halation = 0.09f,
                vignette = 0.11f,
                highlightTintR = 1.0f,
                highlightTintG = 0.89f,
                highlightTintB = 0.72f,
                highlightTintMix = 0.16f,
                matrixR = 1.07f,
                matrixG = 1.02f,
                matrixB = 0.90f
            )
        ),
        FilmPreset(
            id = "sora_100_light",
            name = "Sora 100: SoraLight1.0",
            shortLabel = "S100",
            category = LutCategory.KODAK,
            taglineKey = "sora_100",
            accentHex = 0xFF72C8FF,
            shaderParams = FilmShaderParams(
                contrast = 1.02f,
                saturation = 1.06f,
                shadowLift = 0.055f,
                highlightRolloff = 0.28f,
                colorChrome = 0.12f,
                grain = 0.045f,
                halation = 0.12f,
                vignette = 0.07f,
                shadowTintR = 0.08f,
                shadowTintG = 0.13f,
                shadowTintB = 0.18f,
                shadowTintMix = 0.10f,
                highlightTintR = 1.0f,
                highlightTintG = 0.96f,
                highlightTintB = 0.89f,
                highlightTintMix = 0.14f,
                blueSatBoost = 0.14f,
                matrixR = 1.01f,
                matrixG = 1.01f,
                matrixB = 1.04f
            )
        )
    )

    val originalPreset = FilmPreset(
        id = "original",
        name = "Original",
        shortLabel = "RAW",
        category = LutCategory.ALL,
        taglineKey = "original",
        accentHex = 0xFF8C96A3,
        shaderParams = FilmShaderParams(
            contrast = 1.0f,
            saturation = 1.0f,
            grain = 0.0f,
            vignette = 0.0f
        ),
        isOriginalBypass = true
    )

    val builtInPresets: List<FilmPreset> = coreNinePresets + studioExtraPresets

    fun findById(id: String, customPresets: List<FilmPreset> = emptyList()): FilmPreset {
        if (id == originalPreset.id) return originalPreset
        return (builtInPresets + customPresets).firstOrNull { it.id == id } ?: coreNinePresets.first()
    }
}
