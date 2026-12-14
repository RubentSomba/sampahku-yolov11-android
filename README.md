# SampahKu - Garbage Classification with YOLOv11n

## Identitas Kelompok
| Nama | NIM |
|------|-----|
| Sandy Eka Wahyu Ramadhani | 243107030113 |
| Mochammad Ananda Rubent Somba | 243107030024 |

## Deskripsi Project
**SampahKu** adalah sistem klasifikasi sampah otomatis menggunakan model **YOLOv11n** (You Only Look Once version 11 nano) untuk mendeteksi dan mengklasifikasikan 3 jenis sampah: **Paper**, **Plastic**, dan **Wet Waste**. Project ini dikembangkan sebagai bagian dari mata kuliah Kecerdasan Buatan.

## Dataset
- **Sumber**: [Roboflow Universe - Garbage Detector 2](https://universe.roboflow.com/projects-rc40j/garbage-detector-2sv5t/dataset/2)
- **Jumlah Gambar**: 4.327 gambar
- **Kelas**: 3 kelas
  - Paper
  - Plastic
  - Wet Waste
- **Split Data**:
  - Training: 3.670 gambar
  - Validation: 410 gambar
  - Testing: 247 gambar

## Arsitektur Model
- **Model**: YOLOv11n (nano variant)
- **Framework**: Ultralytics YOLO
- **Input Size**: 640×640
- **Batch Size**: 16
- **Epochs**: 50

## Struktur Project
```
pert16-uas/
├── Garbage-Detector-2/          # Dataset dari Roboflow
│   ├── train/images/            # 3.670 gambar training
│   ├── train/labels/            # Label training (YOLO format)
│   ├── valid/images/            # 410 gambar validasi
│   ├── valid/labels/            # Label validasi
│   ├── test/images/             # 247 gambar testing
│   ├── test/labels/             # Label testing
│   └── data.yaml                # Konfigurasi dataset
├── ml-yolo/                     # Scripts pelatihan & evaluasi
│   ├── train.py                 # Training YOLOv11n (50 epochs)
│   ├── export_tflite.py         # Export model ke TFLite + labels.txt
│   └── test_predict.py          # Inferensi pada 6 gambar test acak
├── runs/detect/train/           # Output training (weights, logs)
│   └── weights/best.pt          # Model terbaik
└── README.md                    # Dokumentasi ini
```

## Cara Menjalankan

### 1. Install Dependencies
```bash
pip install ultralytics
```

### 2. Training Model
```bash
cd ml-yolo
python train.py
```
Output: `runs/detect/train/weights/best.pt` + metrik Precision, Recall, mAP50, mAP50-95

### 3. Export ke TFLite
```bash
python export_tflite.py
```
Output: `best.tflite` (atau `best_float32.tflite`) + `labels.txt`

### 4. Test Prediksi
```bash
python test_predict.py
```
Output: 6 gambar hasil prediksi di `ml-yolo/sample_results/`

## Hasil Evaluasi (Contoh)
| Metrik | Nilai |
|--------|-------|
| Precision | ~0.XX |
| Recall | ~0.XX |
| mAP@50 | ~0.XX |
| mAP@50-95 | ~0.XX |

*Nilai akan terisi setelah training selesai.*

## Referensi
- [Ultralytics YOLOv11 Documentation](https://docs.ultralytics.com/models/yolo11/)
- [Roboflow Dataset](https://universe.roboflow.com/projects-rc40j/garbage-detector-2sv5t/dataset/2)