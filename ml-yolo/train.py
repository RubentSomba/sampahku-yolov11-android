from ultralytics import YOLO

def main():
    model = YOLO("yolo11n.pt")
    
    results = model.train(
        data="../Garbage-Detector-2/data.yaml",
        epochs=50,
        imgsz=640,
        batch=16,
        project="runs/detect",
        name="train",
        exist_ok=True
    )
    
    metrics = model.val()
    
    print("\n=== Validation Metrics ===")
    print(f"Precision: {metrics.box.mp:.4f}")
    print(f"Recall: {metrics.box.mr:.4f}")
    print(f"mAP50: {metrics.box.map50:.4f}")
    print(f"mAP50-95: {metrics.box.map:.4f}")

if __name__ == "__main__":
    main()