from ultralytics import YOLO

def main():
    model = YOLO("runs/detect/train/weights/best.pt")
    
    model.export(format="tflite", imgsz=640)
    
    classes = ["Paper", "Plastic", "Wet Waste"]
    with open("labels.txt", "w") as f:
        for cls in classes:
            f.write(cls + "\n")
    
    print("Exported to TFLite successfully")
    print("labels.txt written with classes:", classes)

if __name__ == "__main__":
    main()