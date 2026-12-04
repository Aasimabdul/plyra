"""Prints downscaled screenshots as base64 so they can be reviewed from the job log."""
import base64, io, pathlib, sys
from PIL import Image

for path in sorted(pathlib.Path(sys.argv[1]).glob("*.png")):
    try:
        image = Image.open(path).convert("RGB")
    except Exception:
        continue
    image.thumbnail((420, 420))
    buffer = io.BytesIO()
    image.save(buffer, "JPEG", quality=55)
    print(f"SHOT {path.stem} {base64.b64encode(buffer.getvalue()).decode()}")
