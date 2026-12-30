#!/usr/bin/env python3
"""Makes models that are nothing but a header, enough for SwarmUI to list them. Needs SwarmUI's folder as the argument."""
import base64
import io
import json
import struct
import sys
from pathlib import Path

from comfy import paint, encoded

root = Path(sys.argv[1]) / "Models"


def model(path, seed=None, folder=root, size=4, **facts):
    header = {"modelspec.sai_model_spec": "1.0.0", **{"modelspec." + key: value for key, value in facts.items()}}
    if seed is not None:
        header["modelspec.thumbnail"] = "data:image/jpeg;base64," + base64.b64encode(encoded(paint(256, 256, seed), "JPEG", quality=85)).decode()
    text = json.dumps({"__metadata__": header, "nothing": {"dtype": "F32", "shape": [size // 4], "data_offsets": [0, size]}}).encode()
    text += b" " * (-len(text) % 8)
    file = folder / path
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_bytes(struct.pack("<Q", len(text)) + text + b"\0" * size)


model("Stable-Diffusion/demo/meadow-xl.safetensors", 11, title="Meadow XL", architecture="stable-diffusion-xl-v1-base", resolution="1024x1024", author="Somebody",
      description="Made for <b>landscapes</b>.\nSee <a href=\"https://example.org\">its page</a>.", usage_hint="Steps 20 to 30, CFG 5 to 7", tags="landscape, painting", license="CC0")
model("Stable-Diffusion/demo/dusk-flux.safetensors", 25, title="Dusk", architecture="Flux.1-dev", resolution="1024x1024", author="Somebody", description="Evenings only.", license="CC0", trigger_phrase="dusk light")
model("Lora/watercolor.safetensors", 3, title="Watercolor", architecture="stable-diffusion-xl-v1-base/lora", trigger_phrase="watercolor painting", description="Soft and wet.", lora_default_weight="0.8", usage_hint="Negative: photo, sharp edges")
model("Lora/styles/ink-lines.safetensors", 8, title="Ink lines", architecture="stable-diffusion-xl-v1-base/lora", trigger_phrase="ink lines; black and white")
model("Lora/flux-grain.safetensors", 14, title="Film grain", architecture="Flux.1-dev/lora", description="Like in the old days.<br><b>Negative prompt:</b> clean, digital")
model("VAE/sdxl-vae.safetensors", title="SDXL VAE", architecture="stable-diffusion-xl-v1/vae")

cards = Path(sys.argv[1]) / "Data" / "Wildcards"
cards.mkdir(parents=True, exist_ok=True)
(cards / "weather.txt").write_text("sunny\nfoggy\nafter the rain\nfirst snow\n")

# Somewhere on the internet, to be downloaded from there. At port 8083, see nginx.conf
model("new-lora.safetensors", 21, folder=Path(sys.argv[1]).parent / "files", size=16_000_000, architecture="stable-diffusion-xl-v1-base/lora")
model("new-model.safetensors", 33, folder=Path(sys.argv[1]).parent / "files", architecture="stable-diffusion-xl-v1-base", resolution="1024x1024")
