import assert from 'node:assert/strict';
import { mkdir, writeFile } from 'node:fs/promises';
import { showroom } from './showroom.mjs';

const palette = {
  slab: '#424A50', floor: '#D1A87D', plaster: '#F0E7D9', wood: '#AA7753',
  rug: '#C9D0B4', sofa: '#728678', cushion: '#99AA92', cabinet: '#C59668',
  addition: '#207E6C', route: '#51EDBA', gap: '#FF865E', marker: '#FFDA95',
};

const faces = [
  [[1, 0, 0], [1, 5, 7, 3]], [[-1, 0, 0], [4, 0, 2, 6]],
  [[0, 1, 0], [2, 3, 7, 6]], [[0, -1, 0], [4, 5, 1, 0]],
  [[0, 0, 1], [5, 4, 6, 7]], [[0, 0, -1], [0, 1, 3, 2]],
];
const corners = [
  [-.5, -.5, -.5], [.5, -.5, -.5], [-.5, .5, -.5], [.5, .5, -.5],
  [-.5, -.5, .5], [.5, -.5, .5], [-.5, .5, .5], [.5, .5, .5],
];
const triangleOrder = [0, 2, 1, 0, 3, 2];
const unitGeometry = faces.flatMap(([, face]) => triangleOrder.flatMap(index => corners[face[index]]));
const normals = faces.flatMap(([normal]) => triangleOrder.flatMap(() => normal));
const miniScale = 0.16;

function linearColor(hex) {
  return [1, 3, 5].map(index => {
    const value = Number.parseInt(hex.slice(index, index + 2), 16) / 255;
    return value < 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4;
  });
}

function axisRotation(axis, angle) {
  return [...axis.map(value => value * Math.sin(angle / 2)), Math.cos(angle / 2)];
}

function arc(from, to, t, lift) {
  const point = from.map((value, index) => value + (to[index] - value) * t);
  point[1] += 0.065 + lift * 4 * t * (1 - t);
  return point;
}

function sceneFor(room, direction) {
  const chunks = [];
  const gltf = {
    asset: { version: '2.0', generator: 'Whisker 25cm showroom' },
    scene: 0, scenes: [{ nodes: [0] }],
    nodes: [{ name: 'Presentation tilt', rotation: axisRotation([1, 0, 0], 0.29), children: [1] }, {
      name: 'Room in metres', scale: [miniScale, miniScale, miniScale],
      rotation: axisRotation([0, 1, 0], -0.23), translation: [0, -0.12, 0], children: [],
    }],
    accessors: [], bufferViews: [], buffers: [], materials: [], meshes: [],
  };

  function floats(values, type, elements, bounds = {}, target) {
    const bytes = Buffer.alloc(values.length * 4);
    values.forEach((value, index) => bytes.writeFloatLE(value, index * 4));
    const bufferView = gltf.bufferViews.length;
    const byteOffset = chunks.reduce((sum, chunk) => sum + chunk.length, 0);
    gltf.bufferViews.push({ buffer: 0, byteOffset, byteLength: bytes.length, target });
    chunks.push(bytes);
    return gltf.accessors.push({ bufferView, componentType: 5126, count: values.length / elements, type, ...bounds }) - 1;
  }

  const position = floats(unitGeometry, 'VEC3', 3, { min: corners[0], max: corners[7] }, 34962);
  const normal = floats(normals, 'VEC3', 3, {}, 34962);
  const materials = [...new Set(room.parts.map(part => part[3]))];
  materials.push(...(direction === 'before' ? ['gap'] : ['route', 'marker']));
  for (const name of materials) {
    const color = linearColor(palette[name]);
    const glowing = ['route', 'gap', 'marker'].includes(name);
    gltf.materials.push({ name, pbrMetallicRoughness: { baseColorFactor: [...color, 1], metallicFactor: 0, roughnessFactor: 0.85 },
      ...(glowing && { emissiveFactor: color.map(channel => channel * 0.8) }) });
    gltf.meshes.push({ primitives: [{ attributes: { POSITION: position, NORMAL: normal }, material: materials.indexOf(name) }] });
  }

  function block(name, translation, scale, color, rotation, parent = 1) {
    const index = gltf.nodes.push({ name, translation, scale, mesh: materials.indexOf(color), rotation }) - 1;
    gltf.nodes[parent].children.push(index);
    return index;
  }

  function stroke(name, a, b, width, color) {
    const delta = b.map((value, index) => value - a[index]);
    const length = Math.hypot(...delta);
    const center = a.map((value, index) => value + delta[index] / 2);
    const sideways = Math.hypot(delta[0], delta[2]);
    const rotation = sideways > 1e-8
      ? axisRotation([delta[2] / sideways, 0, -delta[0] / sideways], Math.acos(delta[1] / length))
      : axisRotation([1, 0, 0], delta[1] < 0 ? Math.PI : 0);
    block(name, center, [width, length + width * 0.2, width], color, rotation);
  }

  room.parts.forEach(part => block(...part));
  if (direction === 'before') {
    for (const [from, to] of room.gaps) {
      for (let i = 0; i < 12; i += 2) {
        stroke('Broken route', arc(from, to, i / 12, .16), arc(from, to, (i + 1) / 12, .16), .030, 'gap');
      }
    }
    for (const [x, y, z] of room.stops) {
      block('Landing', [x, y + .07, z], [.12, .12, .12], 'gap', axisRotation([0, 0, 1], Math.PI / 4));
    }
  } else {
    const route = direction === 'down' ? [...room.route].reverse() : room.route;
    const samples = [];
    for (let segment = 1; segment < route.length; segment++) {
      const from = route[segment - 1];
      const to = route[segment];
      const lift = Math.abs(to[1] - from[1]) < .04 ? .01 : .20;
      for (let i = 0; i < 12; i++) {
        const a = arc(from, to, i / 12, lift);
        const b = arc(from, to, (i + 1) / 12, lift);
        stroke('Connected route', a, b, .027, 'route');
        samples.push([a[0], a[1] + .065, a[2]]);
      }
      const mid = arc(from, to, .63, lift);
      const tail = arc(from, to, .49, lift);
      const heading = Math.atan2(mid[2] - tail[2], mid[0] - tail[0]);
      for (const side of [-1, 1]) {
        const angle = heading + side * 0.55;
        stroke('Direction arrow', mid, [mid[0] - .15 * Math.cos(angle), mid[1] - .025, mid[2] - .15 * Math.sin(angle)], .025, 'route');
      }
    }
    const [x, y, z] = route.at(-1);
    samples.push([x, y + .13, z]);
    const marker = gltf.nodes.push({ name: 'Cat route marker', translation: samples[0], children: [] }) - 1;
    gltf.nodes[1].children.push(marker);
    block('Head', [0, 0, 0], [.16, .11, .125], 'marker', undefined, marker);
    for (const side of [-1, 1]) {
      block('Ear', [side * .058, .062, .004], [.054, .054, .065], 'marker', axisRotation([0, 0, 1], Math.PI / 4), marker);
      block('Eye', [side * .034, .006, .066], [.012, .014, .007], 'slab', undefined, marker);
    }
    const duration = (route.length - 1) * .68;
    const time = floats(samples.map((_, index) => index * duration / (samples.length - 1)), 'SCALAR', 1, { min: [0], max: [Math.fround(duration)] });
    const translation = floats(samples.flat(), 'VEC3', 3);
    gltf.animations = [{ name: 'Follow route', samplers: [{ input: time, output: translation, interpolation: 'LINEAR' }],
      channels: [{ sampler: 0, target: { node: marker, path: 'translation' } }] }];
  }
  const bin = Buffer.concat(chunks);
  gltf.buffers.push({ byteLength: bin.length });
  const unpadded = Buffer.from(JSON.stringify(gltf));
  const json = Buffer.concat([unpadded, Buffer.alloc((4 - unpadded.length % 4) % 4, 32)]);
  const header = Buffer.alloc(20);
  header.write('glTF', 0);
  header.writeUInt32LE(2, 4);
  header.writeUInt32LE(28 + json.length + bin.length, 8);
  header.writeUInt32LE(json.length, 12);
  header.write('JSON', 16);
  const binHeader = Buffer.alloc(8);
  binHeader.writeUInt32LE(bin.length, 0);
  binHeader.write('BIN\0', 4);
  return Buffer.concat([header, json, binHeader, bin]);
}

const before = showroom(false);
const after = showroom(true);
assert.equal(before.route.length, 0);
assert.equal(after.route.length, 7);
assert.equal(after.parts.length - before.parts.length, 3);
const assets = new URL('../app/src/main/assets/', import.meta.url);
await mkdir(assets, { recursive: true });
for (const direction of ['before', 'up', 'down']) {
  await writeFile(new URL(`room-${direction}.glb`, assets), sceneFor(direction === 'before' ? before : after, direction));
}
