import random
import os
from pathlib import Path
from ultralytics import YOLO

def main():
    test_images_dir = Path("../Garbage-Detector-2/test/images")
    image_files = list(test_images_dir.glob("*.jpg")) + list(test_images_dir.glob("*.png")) + list(test_images_dir.glob("*.jpeg"))
    
    if len(image_files) < 6:
        print(f"Only {len(image_files)} images found, using all of them")
        sample_images = image_files
    else:
        sample_images = random.sample(image_files, 6)
    
    output_dir = Path("sample_results")
    output_dir.mkdir(parents=True, exist_ok=True)
    
    model = YOLO("runs/detect/train/weights/best.pt")
    
    for img_path in sample_images:
        results = model.predict(
            source=str(img_path),
            conf=0.25,
            save=True,
            project="sample_results",
            name="",
            exist_ok=True
        )
        print(f"Processed: {img_path.name}")
    
    print(f"\nResults saved to: {output_dir.absolute()}")

if __name__ == "__main__":
    main()