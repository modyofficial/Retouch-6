# MIX RETOUCH (Ready-to-Build on GitHub)

## خطوة واحدة فقط عليك:
1. حط أيقونة التطبيق في:
   `app/src/main/res/mipmap-xxxhdpi/ic_launcher.png`

## كل الباقي أوتوماتيك:
- **GitHub Actions** هيحمل موديلات الذكاء الاصطناعي التقيلة تلقائياً أثناء البناء:
  1. `face_landmarker.task` (MediaPipe 478 3D Landmarks)
  2. `bisenet_face_parsing.onnx` (BiSeNet Face/Skin Parsing)
  3. `depth_anything_v2.onnx` (Depth Anything V2 Small ONNX Quantized)
- هيبني ملف **APK** جاهز للتثبيت في تبويب **Actions -> MIX-RETOUCH-APK**.
