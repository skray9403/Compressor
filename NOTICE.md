# Third-party notices

## U²-NetP model

The background-removal model is distributed through the rembg project and originates from U²-Net by Xuebin Qin, Zichen Zhang, Chenyang Huang, Masood Dehghan, Osmar R. Zaiane and Martin Jagersand.

- Model: U²-NetP (u2netp.onnx)
- Distribution: https://github.com/danielgatis/rembg
- Model source: https://github.com/xuebinqin/U-2-Net
- Expected file size: 4,574,861 bytes
- SHA-256: `309c8469258dda742793dce0ebea8e6dd393174f89934733ecc8b14c76f4ddd8`
- License: Apache License 2.0; full text is in `LICENSES/U2NET-MODEL-APACHE-2.0.txt`

## ONNX Runtime Android

The app uses Microsoft's ONNX Runtime Android library, `com.microsoft.onnxruntime:onnxruntime-android`, distributed under the MIT License. The license text is in `LICENSES/ONNX-RUNTIME-MIT.txt`.

The app downloads the model on first use, verifies its digest, and performs inference locally. Selected images are not uploaded.
