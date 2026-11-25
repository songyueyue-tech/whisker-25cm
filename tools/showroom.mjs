// x, y and z are metres in the sample room. The window is on the back wall.
const room = [
  ['Floor slab', [0, -0.075, 0], [4.60, 0.15, 3.20], 'slab'],
  ['Oak flooring', [0, 0.005, 0], [4.57, 0.01, 3.17], 'floor'],
  ['Back wall under window', [0, 0.42, -1.62], [4.60, 0.84, 0.09], 'plaster'],
  ['Back wall left of window', [-1.125, 1.36, -1.62], [2.35, 1.04, 0.09], 'plaster'],
  ['Back wall right of window', [1.99, 1.36, -1.62], [0.62, 1.04, 0.09], 'plaster'],
  ['Window head', [0.87, 1.84, -1.62], [1.66, 0.08, 0.10], 'wood'],
  ['Window left frame', [0.068, 1.34, -1.62], [0.055, 0.95, 0.10], 'wood'],
  ['Window right frame', [1.66, 1.34, -1.62], [0.055, 0.95, 0.10], 'wood'],
  ['Window centre frame', [0.87, 1.34, -1.62], [0.045, 0.95, 0.10], 'wood'],
  ['Left cutaway wall', [-2.29, 0.70, -0.51], [0.10, 1.40, 2.14], 'plaster'],
  ['Window perch', [0.87, 0.84, -1.38], [1.70, 0.07, 0.40], 'wood'],
  ['Rug', [-0.25, 0.019, 0.55], [2.70, 0.025, 1.70], 'rug'],
  ['Sofa plinth', [-1.58, 0.18, 0.13], [0.95, 0.29, 1.85], 'sofa'],
  ['Sofa seat', [-1.52, 0.355, 0.13], [0.81, 0.13, 1.58], 'cushion'],
  ['Sofa back', [-1.98, 0.49, 0.13], [0.17, 0.60, 1.90], 'sofa'],
  ['Sofa arm', [-1.58, 0.37, 1.00], [0.96, 0.38, 0.15], 'sofa'],
  ['Sofa arm', [-1.58, 0.37, -0.74], [0.96, 0.38, 0.15], 'sofa'],
  ['Tall cabinet', [1.89, 0.825, -1.12], [0.62, 1.65, 0.74], 'wood'],
  ['Cabinet door left', [1.74, 0.82, -0.738], [0.27, 1.53, 0.026], 'cabinet'],
  ['Cabinet door right', [2.035, 0.82, -0.738], [0.27, 1.53, 0.026], 'cabinet'],
  ['Cabinet handle', [1.81, 0.87, -0.712], [0.025, 0.18, 0.025], 'slab'],
  ['Cabinet handle', [1.96, 0.87, -0.712], [0.025, 0.18, 0.025], 'slab'],
];

const places = {
  floor: { position: [-0.80, 0.012, 0.18] },
  stool: { position: [-0.76, 0.28, -0.63], addition: true },
  step: { position: [-0.18, 0.55, -1.33], addition: true },
  sill: { position: [0.45, 0.875, -1.34] },
  lookout: { position: [0.92, 0.875, -1.34] },
  shelf: { position: [1.30, 1.26, -1.28], addition: true },
  cabinet: { position: [1.91, 1.65, -1.17] },
};

const links = [
  ['floor', 'sill'], ['lookout', 'cabinet'],
  ['floor', 'stool'], ['stool', 'step'], ['step', 'sill'],
  ['sill', 'lookout'], ['lookout', 'shelf'], ['shelf', 'cabinet'],
];

// A deliberately conservative demonstration profile, not installation guidance.
const profile = { rise: 0.45, reach: 0.95 };

export function showroom(retrofitted) {
  const graph = Object.keys(places).filter(id => retrofitted || !places[id].addition);
  const parents = new Map([['floor', null]]);
  const queue = ['floor'];
  for (const current of queue) {
    for (const pair of links) {
      if (!pair.includes(current)) continue;
      const next = pair.find(id => id !== current);
      if (!graph.includes(next) || parents.has(next)) continue;
      const [x, y, z] = places[current].position;
      const [nextX, nextY, nextZ] = places[next].position;
      if (Math.abs(nextY - y) > profile.rise || Math.hypot(nextX - x, nextZ - z) > profile.reach) continue;
      parents.set(next, current);
      queue.push(next);
    }
  }

  const reached = [];
  if (parents.has('cabinet')) {
    for (let id = 'cabinet'; id != null; id = parents.get(id)) reached.unshift(id);
  }
  const parts = [...room];
  if (retrofitted) {
    parts.push(
      ['Freestanding step', [-0.76, 0.14, -0.63], [0.55, 0.28, 0.52], 'addition'],
      ['Wall step', [-0.18, 0.52, -1.37], [0.54, 0.06, 0.43], 'addition'],
      ['Upper landing', [1.30, 1.23, -1.29], [0.57, 0.06, 0.55], 'addition'],
    );
  }
  return {
    parts,
    route: reached.map(id => places[id].position),
    stops: [places.floor.position, places.sill.position, places.cabinet.position],
    gaps: [['floor', 'sill'], ['lookout', 'cabinet']].map(pair => pair.map(id => places[id].position)),
  };
}
