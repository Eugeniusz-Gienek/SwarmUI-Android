#!/usr/bin/env python3
"""Pretends to be a ComfyUI, so that a real SwarmUI can be tested without a graphics card and without any model.

It takes SwarmUI's workflows, sends progress and previews the way ComfyUI does, and paints a landscape instead of asking
a model. Same seed, same landscape.
"""
import asyncio
import base64
import io
import json
import random
import struct
import sys
import uuid
from pathlib import Path

import numpy as np
from aiohttp import WSMsgType, web
from PIL import Image, ImageFilter

SAMPLERS = ["euler", "euler_ancestral", "heun", "dpmpp_2m", "dpmpp_2m_sde", "dpmpp_3m_sde", "ddim", "uni_pc", "lcm", "res_multistep", "deis", "ipndm"]
SCHEDULERS = ["normal", "karras", "exponential", "simple", "sgm_uniform", "ddim_uniform", "beta", "turbo"]
STEP = float(sys.argv[2]) if len(sys.argv) > 2 else 0.12
MODELS = Path(sys.argv[3]) if len(sys.argv) > 3 else None

sockets = {}
queue = asyncio.Queue()
stopped = set()
running = None


def paint(width, height, seed):
    """A sky, a sun and some hills."""
    rng = np.random.default_rng(seed % (1 << 32))
    skies = [((24, 32, 74), (247, 146, 86)), ((12, 74, 94), (252, 214, 142)), ((58, 28, 84), (250, 128, 114)), ((20, 90, 120), (240, 236, 200)), ((36, 40, 60), (170, 190, 210))]
    top, low = (np.array(c, float) for c in skies[int(rng.integers(len(skies)))])
    y = np.linspace(0, 1, height)[:, None, None]
    picture = np.repeat(top * (1 - y) ** 1.3 + low * (1 - (1 - y) ** 1.3), width, axis=1)
    sun_x, sun_y, size = rng.uniform(.2, .8) * width, rng.uniform(.25, .5) * height, min(width, height) * rng.uniform(.05, .11)
    yy, xx = np.mgrid[0:height, 0:width]
    away = np.hypot(xx - sun_x, yy - sun_y)
    glow = np.exp(-away / (size * 3))[..., None]
    picture = picture * (1 - glow * .7) + np.array([255, 236, 190]) * glow * .7
    picture = np.where((away < size)[..., None], np.array([255, 244, 214], float), picture)
    x = np.linspace(0, 1, width)
    layers = 5
    for layer in range(layers):
        ridge = np.zeros(width)
        for octave in range(1, 7):
            ridge += np.sin(x * np.pi * 2 * octave * rng.uniform(.6, 1.7) + rng.uniform(0, 6.3)) / octave ** 1.25 * rng.uniform(.5, 1)
        line = (.52 + layer * .1 + ridge * .045 * (1.4 - layer * .15)) * height
        part = (layer + 1) / layers
        color = low * (1 - part) * .75 + np.array([18, 30, 34]) * part + top * .12
        picture = np.where((yy > line[None, :])[..., None], color, picture)
    picture += rng.normal(0, 2.2, (height, width, 1))
    return Image.fromarray(np.clip(picture, 0, 255).astype(np.uint8))


def facts(workflow):
    width = height = None
    steps, seed = 0, 1
    for node in workflow.values():
        inputs = node.get("inputs", {})
        if isinstance(inputs.get("width"), int) and isinstance(inputs.get("height"), int):
            width, height = inputs["width"], inputs["height"]
        if isinstance(inputs.get("steps"), int):
            steps += max(0, min(inputs["steps"], inputs.get("end_at_step", 10000)) - inputs.get("start_at_step", 0))
        for key in ("seed", "noise_seed"):
            if isinstance(inputs.get(key), int):
                seed = inputs[key]
    return width or 1024, height or 1024, steps, seed


def cut_out(workflow):
    """Pretends to remove the background: the upper third of the picture that came along gets transparent."""
    if not any(node.get("class_type") == "SwarmRemBg" for node in workflow.values()):
        return None
    for node in workflow.values():
        for value in node.get("inputs", {}).values():
            if not isinstance(value, str) or len(value) < 1000:
                continue
            try:
                image = Image.open(io.BytesIO(base64.b64decode(value.split(",")[-1]))).convert("RGBA")
            except (ValueError, OSError):
                continue
            stays = Image.new("L", image.size, 255)
            stays.paste(0, (0, 0, image.width, image.height // 3))
            image.putalpha(stays)
            return image
    return None


def encoded(image, kind, **how):
    out = io.BytesIO()
    image.save(out, kind, **how)
    return out.getvalue()


async def say(client, data):
    socket = sockets.get(client)
    if socket is None or socket.closed:
        return
    if isinstance(data, bytes):
        await socket.send_bytes(data)
    else:
        await socket.send_str(json.dumps(data))


async def tell_everybody():
    """ComfyUI does this whenever its queue changes, and SwarmUI relies on it: after a stop it leaves one message unread."""
    for client in list(sockets):
        await say(client, {"type": "status", "data": {"status": {"exec_info": {"queue_remaining": queue.qsize() + (running is not None)}}}})


async def work():
    global running
    while True:
        prompt, client, workflow = await queue.get()
        if prompt in stopped:
            continue
        running = prompt
        width, height, steps, seed = facts(workflow)
        print("Paints", width, height, "steps", steps, "seed", seed, "nodes", len(workflow), flush=True)
        await say(client, {"type": "execution_start", "data": {"prompt_id": prompt}})
        nodes = list(workflow)
        for node in nodes[:3]:
            await say(client, {"type": "executing", "data": {"node": node, "prompt_id": prompt}})
            await asyncio.sleep(STEP / 2)
        without = cut_out(workflow)
        if without is not None:
            await say(client, {"type": "executing", "data": {"node": "9", "prompt_id": prompt}})
            await say(client, {"type": "progress", "data": {"value": 0, "max": 12345, "prompt_id": prompt, "node": "9"}})
            await say(client, struct.pack(">II", 1, 2) + encoded(without, "PNG"))
        elif steps > 0:
            picture = await asyncio.to_thread(paint, width, height, seed)
            small = picture.copy()
            small.thumbnail((320, 320))
            noise = Image.effect_noise(small.size, 120).convert("RGB")
            for step in range(1, steps + 1):
                if prompt in stopped:
                    break
                part = step / steps
                look = Image.blend(noise, small.filter(ImageFilter.GaussianBlur(7 * (1 - part))), min(1, .25 + part))
                await say(client, {"type": "progress", "data": {"value": step, "max": steps, "prompt_id": prompt, "node": "10"}})
                await say(client, struct.pack(">II", 1, 1) + encoded(look, "JPEG", quality=70))
                await asyncio.sleep(STEP)
            if prompt not in stopped:
                # 9 is SwarmUI's node for the finished picture, and 12345 announces it
                await say(client, {"type": "executing", "data": {"node": "9", "prompt_id": prompt}})
                await say(client, {"type": "progress", "data": {"value": 0, "max": 12345, "prompt_id": prompt, "node": "9"}})
                await say(client, struct.pack(">II", 1, 2) + encoded(picture, "PNG"))
        await say(client, {"type": "executing", "data": {"node": None, "prompt_id": prompt}})
        running = None
        await tell_everybody()


def choice(values):
    return [values, {}]


def files(folder):
    """What's there right now. SwarmUI only asks when it starts and when somebody wants a full refresh, and refuses whatever isn't in here."""
    place = MODELS / folder if MODELS else None
    return sorted(file.relative_to(place).as_posix() for file in place.rglob("*.safetensors")) if place and place.is_dir() else []


def object_info():
    models, loras = files("Stable-Diffusion") + files("diffusion_models"), files("Lora")
    ksampler = {"sampler_name": choice(SAMPLERS), "scheduler": choice(SCHEDULERS)}
    nodes = {
        "CheckpointLoaderSimple": {"ckpt_name": choice(models)}, "UNETLoader": {"unet_name": choice(models)}, "LoraLoader": {"lora_name": choice(loras)},
        "VAELoader": {"vae_name": choice(files("VAE"))}, "ControlNetLoader": {"control_net_name": choice([])}, "CLIPVisionLoader": {"clip_name": choice([])},
        "KSampler": ksampler, "SwarmKSampler": ksampler, "UpscaleModelLoader": {"model_name": choice(["4x-pretend.pth"])},
    }
    for name in ("SwarmLoadImageB64", "SwarmSaveImageWS", "SwarmJustLoadTheModelPlease", "SwarmLatentBlendMasked", "FreeU", "EmptyLatentImage", "VAEDecode", "VAEEncode"):
        nodes[name] = {}
    return {name: {"input": {"required": inputs}, "output": [], "name": name, "display_name": name, "category": "test"} for name, inputs in nodes.items()}


routes = web.RouteTableDef()


@routes.get("/api/object_info")
async def info(request):
    return web.json_response(object_info())


@routes.get("/api/features")
async def features(request):
    return web.json_response({})


@routes.get("/api/system_stats")
async def stats(request):
    return web.json_response({"system": {}, "devices": []})


@routes.get("/api/history/{id}")
async def history(request):
    return web.json_response({})


@routes.post("/api/prompt")
async def prompt(request):
    data = await request.json()
    number = str(uuid.uuid4())
    await queue.put((number, data.get("client_id"), data["prompt"]))
    await tell_everybody()
    return web.json_response({"prompt_id": number, "number": random.randint(1, 1000), "node_errors": {}})


@routes.post("/api/interrupt")
async def interrupt(request):
    if running:
        stopped.add(running)
    return web.json_response({})


@routes.post("/api/queue")
async def dequeue(request):
    data = json.loads(await request.text() or "{}")
    stopped.update(data.get("delete", []))
    await tell_everybody()
    return web.json_response({})


@routes.post("/api/{other:.*}")
async def anything(request):
    return web.json_response({})


@routes.get("/api/ws")
async def socket(request):
    line = web.WebSocketResponse(max_msg_size=0)
    await line.prepare(request)
    sockets[request.query.get("clientId")] = line
    async for message in line:
        if message.type == WSMsgType.ERROR:
            break
    return line


async def start(app):
    app["work"] = asyncio.create_task(work())


if __name__ == "__main__":
    application = web.Application(client_max_size=1 << 30)
    application.add_routes(routes)
    application.on_startup.append(start)
    web.run_app(application, host="127.0.0.1", port=int(sys.argv[1]) if len(sys.argv) > 1 else 8188, print=None)
