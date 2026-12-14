package com.example.sampahku

import android.graphics.Color

enum class WasteCategory(
    val classIndex: Int,
    val binName: String,
    val categoryDescription: String,
    val colorInt: Int,
    val ttsMessage: String
) {
    PAPER(
        classIndex = 0,
        binName = "TONG BIRU",
        categoryDescription = "Anorganik - Kertas",
        colorInt = Color.parseColor("#1565C0"),
        ttsMessage = "Sampah kertas terdeteksi, masukkan ke tong biru"
    ),
    PLASTIC(
        classIndex = 1,
        binName = "TONG KUNING",
        categoryDescription = "Anorganik - Plastik",
        colorInt = Color.parseColor("#F9A825"),
        ttsMessage = "Sampah plastik terdeteksi, masukkan ke tong kuning"
    ),
    WET_WASTE(
        classIndex = 2,
        binName = "TONG HIJAU",
        categoryDescription = "Organik / Sampah Basah",
        colorInt = Color.parseColor("#2E7D32"),
        ttsMessage = "Sampah basah organik terdeteksi, masukkan ke tong hijau"
    );

    companion object {
        fun fromClassIndex(index: Int): WasteCategory =
            entries.firstOrNull { it.classIndex == index } ?: PAPER
    }
}
