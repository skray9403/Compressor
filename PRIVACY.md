# Privacy Policy for Compressor

**Last updated:** November 29, 2026

Compressor processes selected media locally. It does not include advertising, analytics, user accounts, or telemetry.

## Permissions and file access

- The app uses Android's system photo picker and document picker. It does not scan shared storage.
- The INTERNET permission is used only to download the U²-NetP background-removal model on first use, or again if its cached copy fails integrity verification.
- The model is downloaded from the public rembg GitHub release and verified against a fixed SHA-256 digest before use.
- Photos, videos and PDF documents selected by the user are not uploaded to a server.

## Processing

- Video compression uses Android Media3 on the device.
- Photo compression uses Android bitmap decoding and encoding on the device.
- PDF compression renders each page into an image and writes a new PDF locally. This reduces image resolution but removes selectable/searchable text, links, form fields and the original document's accessibility structure.
- Background removal uses the U²-NetP model with ONNX Runtime on the device. The photo remains local; only the model file is downloaded.

## Third-party components

The background-removal feature uses Microsoft's ONNX Runtime Android library. The U²-NetP model is distributed under Apache License 2.0. See `NOTICE.md` and `LICENSES/U2NET-MODEL-APACHE-2.0.txt`.

The app does not use third-party analytics or advertising SDKs.
