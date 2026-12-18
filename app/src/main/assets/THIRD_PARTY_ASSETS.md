# Third-party assets

## hand_landmarker.task

- What: MediaPipe Hand Landmarker model bundle (float16): a palm detector plus a 21-point hand
  landmark model, used on the device for the camera "air instruments".
- Source URL: https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/latest/hand_landmarker.task
- Downloaded: 2026-12-18
- Size: 7,819,105 bytes
- SHA-256: `fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1`
- Contents: `hand_detector.tflite`, `hand_landmarks_detector.tflite`
- Licence: Apache License 2.0 (Google LLC, MediaPipe), as published with the model on
  https://ai.google.dev/edge/mediapipe/solutions/vision/hand_landmarker (see its model card).
  Apache-2.0 is compatible with distribution inside this MIT-licensed app; the licence text is at
  https://www.apache.org/licenses/LICENSE-2.0
- Runtime: loaded by `com.google.mediapipe:tasks-vision` (Apache-2.0). The model runs entirely on
  the phone; the app has no INTERNET permission and never stores or sends camera images.

To verify the file: `sha256sum app/src/main/assets/hand_landmarker.task`
