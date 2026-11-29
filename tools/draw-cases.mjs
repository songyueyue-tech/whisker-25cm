/**
 * 病例几何 → 图纸 + 坐标表
 *
 * 一个数据源，两处消费（图纸 / 坐标表）。后面 Codex 写 Fixtures 时，坐标表就是规格。
 * 单位一律 mm。原点 = 房间左下（西南）角的地面点，x 向右，z 向房间内侧。
 *
 * 用法：node tools/draw-cases.mjs
 * 输出：docs/showroom/case-a-window-section.svg
 *       docs/showroom/case-bc-plan.svg
 *       docs/showroom/坐标表.md
 */

import fs from 'node:fs';
import path from 'node:path';

const OUT = 'docs/showroom';
const PAPER = '#faf9f4';
const INK = '#1c1c19';
const DIM = '#6a6a63';
const WALL = '#2f2f2b';
const WALK_FILL = '#efe3bd';   // 有效落脚面
const WALK_LINE = '#a5822a';
const BAD = '#a8342a';         // 现状：断链
const GOOD = '#256b4f';        // 处方
const GHOST = '#b9b9b1';       // 仅 C / 前方虚线

/* ───────────── 绘图基元 ───────────── */

const esc = (s) => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;');

function view(o, s, flipZ = true) {
  return (u, v) => [o[0] + u * s, flipZ ? o[1] - v * s : o[1] + v * s];
}

const rect = (x, y, w, h, o = {}) =>
  `<rect x="${x.toFixed(2)}" y="${y.toFixed(2)}" width="${w.toFixed(2)}" height="${h.toFixed(2)}"` +
  ` fill="${o.fill ?? 'none'}" stroke="${o.stroke ?? INK}" stroke-width="${o.sw ?? 1.2}"` +
  (o.dash ? ` stroke-dasharray="${o.dash}"` : '') +
  (o.op ? ` opacity="${o.op}"` : '') + '/>';

const ln = (x1, y1, x2, y2, o = {}) =>
  `<line x1="${x1.toFixed(2)}" y1="${y1.toFixed(2)}" x2="${x2.toFixed(2)}" y2="${y2.toFixed(2)}"` +
  ` stroke="${o.stroke ?? INK}" stroke-width="${o.sw ?? 1.2}"` +
  (o.dash ? ` stroke-dasharray="${o.dash}"` : '') +
  ` stroke-linecap="${o.cap ?? 'butt'}"${o.op ? ` opacity="${o.op}"` : ''}/>`;

const tx = (x, y, s, o = {}) =>
  `<text x="${x.toFixed(2)}" y="${y.toFixed(2)}" fill="${o.fill ?? INK}" font-size="${o.size ?? 11}"` +
  ` font-family="${o.mono === false ? "'Microsoft YaHei','PingFang SC',sans-serif" : "'JetBrains Mono','Consolas',monospace"}"` +
  ` text-anchor="${o.anchor ?? 'start'}"${o.weight ? ` font-weight="${o.weight}"` : ''}` +
  (o.rot ? ` transform="rotate(${o.rot} ${x.toFixed(2)} ${y.toFixed(2)})"` : '') +
  `>${esc(s)}</text>`;

// 水平尺寸：两端 45° 斜杠 + 细尺寸线
const dimH = (x1, x2, y, label, o = {}) => {
  const c = o.color ?? DIM, t = o.tick ?? 4.5;
  return ln(x1, y, x2, y, { stroke: c, sw: 0.8 })
    + ln(x1 - t, y + t, x1 + t, y - t, { stroke: c, sw: 0.9 })
    + ln(x2 - t, y + t, x2 + t, y - t, { stroke: c, sw: 0.9 })
    + tx((x1 + x2) / 2, y - 5, label, { size: o.size ?? 10, fill: c, anchor: 'middle' });
};

const dimV = (y1, y2, x, label, o = {}) => {
  const c = o.color ?? DIM, t = 4.5;
  return ln(x, y1, x, y2, { stroke: c, sw: 0.8 })
    + ln(x - t, y1 + t, x + t, y1 - t, { stroke: c, sw: 0.9 })
    + ln(x - t, y2 + t, x + t, y2 - t, { stroke: c, sw: 0.9 })
    + tx(x - 6, (y1 + y2) / 2, label, { size: o.size ?? 10, fill: c, anchor: 'middle', rot: -90 });
};

// 引出线 + 文字
const leader = (from, to, label, o = {}) => {
  const c = o.color ?? INK;
  return ln(from[0], from[1], to[0], to[1], { stroke: c, sw: 0.8, dash: o.dash })
    + ln(to[0], to[1], to[0] + (o.dx ?? 0), to[1], { stroke: c, sw: 0.8 })
    + tx(to[0] + (o.dx ?? 0) + (o.dx >= 0 ? 3 : -3), to[1] + 3.5, label,
      { size: o.size ?? 10, fill: c, anchor: o.dx >= 0 ? 'start' : 'end' });
};

const defs = () => `
<defs>
  <pattern id="hatch" width="6" height="6" patternTransform="rotate(45)" patternUnits="userSpaceOnUse">
    <line x1="0" y1="0" x2="0" y2="6" stroke="${WALL}" stroke-width="1.1"/>
  </pattern>
  <pattern id="walk" width="7" height="7" patternTransform="rotate(45)" patternUnits="userSpaceOnUse">
    <line x1="0" y1="0" x2="0" y2="7" stroke="${WALK_LINE}" stroke-width="0.9" opacity="0.55"/>
  </pattern>
  <pattern id="ghost" width="5" height="5" patternTransform="rotate(45)" patternUnits="userSpaceOnUse">
    <line x1="0" y1="0" x2="0" y2="5" stroke="${GHOST}" stroke-width="0.8"/>
  </pattern>
  <marker id="ar" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="6" markerHeight="6" orient="auto">
    <path d="M0,0 L10,5 L0,10 z" fill="${GOOD}"/>
  </marker>
  <marker id="arR" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="6" markerHeight="6" orient="auto">
    <path d="M0,0 L10,5 L0,10 z" fill="${BAD}"/>
  </marker>
</defs>`;

/* ═════════════════ 病例 A：窗墙（立面 + 剖面 A-A） ═════════════════ */

const A = {
  room: { w: 4600, d: 3200, h: 2800 },
  window: { x1: 1450, x2: 3150, y1: 1050, y2: 2300 },
  sill: { x1: 1450, x2: 3150, z1: 0, z2: 400, top: 1050, slab: 60, usableZ1: 60 },
  cab: { x1: 3150, x2: 4350, z1: 0, z2: 500, top: 1650 },
  sofa: { x1: 3000, x2: 4600, z1: 1600, z2: 2400, top: 420 },
  step: { x1: 2950, x2: 3400, z1: 850, z2: 1200, top: 750 }, // 处方
};

function sheetA() {
  const W = 1420, H = 880;
  const el = [];
  const push = (s) => el.push(s);

  // —— 立面 1:50 ——
  const o1 = [170, 700], s1 = 0.095, P1 = view(o1, s1, true);
  const X = (mm) => P1(mm, 0)[0];
  const Y = (mm) => P1(0, mm)[1];

  push(tx(170, 108, '① 窗墙立面  1:50', { size: 13, weight: '700', mono: false }));
  push(tx(170, 126, '看 +z 方向（从房间看向窗墙）｜ mm', { size: 10, fill: DIM, mono: false }));

  // 墙面、窗洞
  push(rect(X(0), Y(A.room.h), X(A.room.w) - X(0), Y(0) - Y(A.room.h), { fill: '#f2f1ea', stroke: WALL, sw: 1.4 }));
  push(rect(X(A.window.x1), Y(A.window.y2), X(A.window.x2) - X(A.window.x1), Y(A.window.y1) - Y(A.window.y2),
    { fill: '#eaf0f2', stroke: INK, sw: 1.2 }));
  // 窗框竖梃
  const mid = (A.window.x1 + A.window.x2) / 2;
  push(ln(X(mid), Y(A.window.y1), X(mid), Y(A.window.y2), { stroke: INK, sw: 1 }));
  push(tx(X(mid), Y((A.window.y1 + A.window.y2) / 2) - 4, '窗 1700×1250', { size: 9, fill: DIM, anchor: 'middle', mono: false }));

  // 窗台（台板 + 有效落脚面）
  push(rect(X(A.sill.x1), Y(A.sill.top), X(A.sill.x2) - X(A.sill.x1), (A.sill.slab) * s1, { fill: WALK_FILL, stroke: WALK_LINE, sw: 1.1 }));

  // 高柜
  push(rect(X(A.cab.x1), Y(A.cab.top), X(A.cab.x2) - X(A.cab.x1), Y(0) - Y(A.cab.top),
    { fill: 'none', stroke: INK, sw: 1.3 }));
  push(rect(X(A.cab.x1), Y(A.cab.top) - 5, X(A.cab.x2) - X(A.cab.x1), 5, { fill: WALK_FILL, stroke: WALK_LINE, sw: 0.8 }));

  // 沙发（前方，虚线）
  push(rect(X(A.sofa.x1), Y(A.sofa.top), X(A.sofa.x2) - X(A.sofa.x1), Y(0) - Y(A.sofa.top),
    { fill: 'url(#ghost)', stroke: GHOST, sw: 1.2, dash: '5 3', op: 0.85 }));
  push(tx(X(A.sofa.x1) - 8, Y(A.sofa.top) - 6, '沙发坐面 420（虚线＝在 z=1600 前方）', { size: 9.5, fill: DIM, anchor: 'end', mono: false }));

  // 层高
  push(ln(X(0), Y(A.room.h), X(A.room.w), Y(A.room.h), { stroke: DIM, sw: 0.8, dash: '8 4' }));
  push(tx(X(A.room.w) - 6, Y(A.room.h) + 15, '层高 2800（E3）', { size: 9, fill: DIM, anchor: 'end', mono: false }));

  // 地线
  push(ln(X(0) - 18, Y(0), X(A.room.w) + 18, Y(0), { stroke: WALL, sw: 2 }));

  // 尺寸链
  push(dimH(X(0), X(A.window.x1), Y(0) + 26, '1450'));
  push(dimH(X(A.window.x1), X(A.window.x2), Y(0) + 26, '1700'));
  push(dimH(X(A.window.x2), X(A.cab.x2), Y(0) + 26, '1200'));
  push(dimH(X(A.cab.x2), X(A.room.w), Y(0) + 26, '250'));
  push(dimH(X(0), X(A.room.w), Y(0) + 50, '4600'));

  push(dimV(Y(0), Y(A.window.y1), X(0) - 22, '1050'));
  push(dimV(Y(A.window.y1), Y(A.window.y2), X(0) - 22, '1250'));
  push(dimV(Y(A.window.y2), Y(A.room.h), X(0) - 22, '500'));
  push(dimV(Y(0), Y(A.cab.top), X(A.cab.x2) + 20, '1650'));

  // 高差 600（窗台↔柜顶）
  push(dimV(Y(A.sill.top), Y(A.cab.top), X(A.cab.x1) + 3, '600', { color: WALK_LINE }));
  push(ln(X(A.cab.x1), Y(A.sill.top), X(A.cab.x1) + 40, Y(A.sill.top), { stroke: WALK_LINE, sw: 0.8, dash: '4 3' }));
  push(ln(X(A.cab.x1), Y(A.cab.top), X(A.cab.x1) + 40, Y(A.cab.top), { stroke: WALK_LINE, sw: 0.8, dash: '4 3' }));

  // 注解：直接贴墙面，不用引出线（引出线会压到左侧尺寸链并溢出画布）
  push(tx(X(A.sill.x1) + 8, Y(A.sill.top) + 20, '窗台 1050 · 地面够不到', { size: 10, fill: BAD, mono: false }));
  push(tx(X(A.cab.x2) + 10, Y(A.cab.top) - 12, '柜顶 1650 · 被连带', { size: 10, fill: BAD, mono: false }));
  push(tx(X(A.cab.x2) + 10, Y(A.cab.top) + 2, '唯一通路是窗台', { size: 9, fill: BAD, mono: false }));
  push(tx(X(A.cab.x1) - 4, Y(0) + 108, '↔ 边缘相接 gap=0、高差 600：上得了窗台就上得了柜顶', { size: 9, fill: WALK_LINE, anchor: 'middle', mono: false }));

  // —— 剖面 A-A 1:20 ——
  const o2 = [820, 700], s2 = 0.135, P2 = view(o2, s2, true);
  const Z = (mm) => P2(mm, 0)[0];
  const Y2 = (mm) => P2(0, mm)[1];

  push(tx(820, 108, '② 剖面 A-A  1:20', { size: 13, weight: '700', mono: false }));
  push(tx(820, 126, '切于 x=3050，看 +x 方向｜ z=0 为窗墙', { size: 10, fill: DIM, mono: false }));
  push(`<line x1="820" y1="96" x2="820" y2="150" stroke="${INK}" stroke-width="0"/>`);

  // 墙 + 楼板
  push(rect(Z(-200), Y2(A.room.h) - 6, Z(0) - Z(-200), Y2(0) - Y2(A.room.h) + 6, { fill: 'url(#hatch)', stroke: WALL, sw: 1 }));
  push(rect(Z(-200), Y2(0) + 0, Z(A.room.d) - Z(-200), 10, { fill: 'url(#hatch)', stroke: WALL, sw: 1 }));

  // 窗洞上下（墙体在此断开）
  push(rect(Z(-200), Y2(A.window.y1), Z(0) - Z(-200), Y2(0) - Y2(A.window.y1), { fill: PAPER, stroke: 'none' }));
  push(rect(Z(-200), Y2(A.window.y2), Z(0) - Z(-200), Y2(A.window.y2) - Y2(A.room.h), { fill: PAPER, stroke: 'none' }));
  push(rect(Z(-200), Y2(A.window.y1), Z(0) - Z(-200), Y2(A.window.y1) - Y2(A.window.y2), { fill: '#eaf0f2', stroke: 'none', op: 0.5 }));
  push(ln(Z(-200), Y2(A.window.y2), Z(0), Y2(A.window.y2), { stroke: WALL, sw: 1.3 }));
  push(ln(Z(-200), Y2(A.window.y1), Z(0), Y2(A.window.y1), { stroke: WALL, sw: 1.3 }));

  // 窗台板 + 窗框（占掉靠玻璃一侧）
  push(rect(Z(0), Y2(A.sill.top), Z(A.sill.z2) - Z(0), (A.sill.slab) * s2, { fill: '#e6e2d6', stroke: INK, sw: 1.1 }));
  push(rect(Z(0), Y2(A.window.y2), Z(A.sill.usableZ1) - Z(0), Y2(A.window.y1) - Y2(A.window.y2), { fill: '#c8cfd2', stroke: INK, sw: 0.8 }));
  push(tx(Z(30), Y2(A.window.y1) + 46, '窗框 60', { size: 8, fill: DIM, rot: -90, mono: false }));

  // 有效落脚面（高亮）
  push(rect(Z(A.sill.usableZ1), Y2(A.sill.top) - 5, Z(A.sill.z2) - Z(A.sill.usableZ1), 7,
    { fill: 'url(#walk)', stroke: WALK_LINE, sw: 1.2 }));

  // 沙发剖面
  push(rect(Z(A.sofa.z1), Y2(A.sofa.top), Z(A.sofa.z2) - Z(A.sofa.z1), Y2(0) - Y2(A.sofa.top), { fill: '#e9e6dc', stroke: INK, sw: 1.3 }));
  push(rect(Z(A.sofa.z1), Y2(A.sofa.top) - 5, Z(A.sofa.z2) - Z(A.sofa.z1), 5, { fill: WALK_FILL, stroke: WALK_LINE, sw: 0.8 }));

  // 处方踏板
  push(rect(Z(A.step.z1), Y2(A.step.top), Z(A.step.z2) - Z(A.step.z1), Y2(0) - Y2(A.step.top),
    { fill: 'none', stroke: GOOD, sw: 1.6, dash: '7 4' }));
  push(rect(Z(A.step.z1), Y2(A.step.top) - 5, Z(A.step.z2) - Z(A.step.z1), 5, { fill: '#cfe4d8', stroke: GOOD, sw: 1 }));
  push(tx(Z(A.step.z2) + 6, Y2(A.step.top) - 4, '处方踏板 750', { size: 9.5, fill: GOOD, mono: false }));
  push(tx(Z((A.step.z1 + A.step.z2) / 2), Y2(A.step.top) + 15, '350 投影', { size: 9, fill: GOOD, anchor: 'middle' }));

  // 现状：缺口标在「窗台与踏板之间的空中」，不压在踏板上（否则语义相反）
  const bx = Z(700), by = Y2(880);
  push(ln(bx - 7, by - 7, bx + 7, by + 7, { stroke: BAD, sw: 1.8 }));
  push(ln(bx - 7, by + 7, bx + 7, by - 7, { stroke: BAD, sw: 1.8 }));
  push(ln(Z(A.sill.z2), Y2(A.sill.top) - 4, bx - 9, by, { stroke: BAD, sw: 1.2, dash: '5 3' }));
  push(tx(bx + 8, by - 8, '1200 缺口 · 上跳限 600', { size: 9.5, fill: BAD, mono: false }));

  // 剖面尺寸
  push(dimH(Z(A.sill.z2), Z(A.step.z1), Y2(0) + 26, '450', { color: GOOD }));
  push(dimH(Z(A.step.z2), Z(A.sofa.z1), Y2(0) + 26, '400', { color: GOOD }));
  push(dimH(Z(A.sill.z2), Z(A.sofa.z1), Y2(0) + 50, '1200'));
  push(dimH(Z(A.sill.usableZ1), Z(A.sill.z2), Y2(A.sill.top) + 38, '340 有效净深', { size: 9, color: WALK_LINE }));
  push(dimH(Z(0), Z(A.sill.z2), Y2(0) + 74, '台板 400', { size: 9 }));

  push(dimV(Y2(0), Y2(A.sofa.top), Z(A.sofa.z2) + 16, '420'));
  push(dimV(Y2(0), Y2(A.step.top), Z(A.step.z1) - 14, '750', { color: GOOD }));
  push(dimV(Y2(0), Y2(A.sill.top), Z(A.sill.z2) + 16, '1050'));

  push(dimV(Y2(0), Y2(A.room.h), Z(A.room.d) + 12, '2800'));

  // 地线
  push(ln(Z(-200) - 18, Y2(0) + 10, Z(A.room.d) + 20, Y2(0) + 10, { stroke: WALL, sw: 2 }));

  /* —— 说明栏 —— */
  const rx = 1180, ry = 150;
  const L = (i, s, o = {}) => push(tx(rx, ry + i * 17, s, { size: 10, mono: false, ...o }));
  push(rect(rx - 12, ry - 26, 232, 396, { fill: '#fff', stroke: '#ddd9cc', sw: 1 }));
  L(0, '读图要点', { weight: '700', size: 11 });
  L(1.9, '· 黄色斜纹 = 有效落脚面', { fill: WALK_LINE });
  L(3.4, '  窗台台板 400 扣掉窗框 60 只剩 340', { size: 9, fill: DIM });
  L(5.4, '· 立面只切到窗台和柜的并排关系', { fill: DIM });
  L(6.9, '  剖面只切到窗台与沙发的 1200 缺口', { fill: DIM });
  L(8.4, '  两者不在同一平面，所以分成两张视图', { size: 9, fill: DIM });
  L(10.6, '· 柜顶 1650 被连带判死的机制', { fill: BAD });
  L(12.1, '  窗台 ↔ 柜 高差 600、间隙 0 → 双向通', { size: 9, fill: DIM });
  L(13.6, '  地面 ↔ 柜 1650 > 900 → 上不去', { size: 9, fill: DIM });
  L(15.1, '  柜只能经窗台到达，窗台不通则柜也不通', { size: 9, fill: DIM });
  L(17.3, '· 处方踏板 750 的跳距校验', { fill: GOOD });
  L(18.8, '  沙发→踏板 Δy 330 / 间隙 400 ✓', { size: 9, fill: DIM });
  L(20.3, '  踏板→窗台 Δy 300 / 间隙 450 ✓', { size: 9, fill: DIM });
  L(21.8, '  地面→踏板 750 ≤ 900 ✓（可直接上）', { size: 9, fill: DIM });
  L(23.3, '  → 处方不依赖沙发，踏板本身够得着', { size: 9, fill: DIM });
  L(25.5, '· 结论：垂直领地 12.6 / 25', { weight: '700' });
  L(27.0, '  R 0.5208 · Cov 0.1670 · 19.61−7=12.6', { size: 9, fill: DIM });

  /* —— 图签 —— */
  push(rect(1180, H - 96, 216, 62, { fill: '#fff', stroke: INK, sw: 1 }));
  push(tx(1190, H - 78, 'Whisker 25 · 病例 A 窗墙', { size: 10, weight: '700', mono: false }));
  push(tx(1190, H - 62, '单位 mm ｜ 原点=房间西南地面角', { size: 9, fill: DIM, mono: false }));
  push(tx(1190, H - 46, 'v1.0 ｜ 2026-11-26 ｜ 几何：本图为准', { size: 9, fill: DIM, mono: false }));

  // 标题
  push(tx(170, 46, '病例 A · 高窗台孤岛 — 窗墙立面与剖面', { size: 19, weight: '700', mono: false }));
  push(tx(170, 68, '现状一处理断链，上游空间被连带判死。处方是一条 350 宽的踏板。', { size: 11, fill: DIM, mono: false }));

  return `<svg xmlns="http://www.w3.org/2000/svg" width="${W}" height="${H}" viewBox="0 0 ${W} ${H}">
<rect width="${W}" height="${H}" fill="${PAPER}"/>${defs()}
${el.join('\n')}
</svg>`;
}

/* ═════════════════ 病例 B/C：平面 ═════════════════ */

const BC = {
  room: { w: 6400, d: 5000 },
  // 分区（矩形；起居为 L 形，另给多边形）
  zones: [
    { id: 'Z1 起居', poly: [[0, 0], [6400, 0], [6400, 2600], [4000, 2600], [4000, 3300], [0, 3300]], fill: '#f4f1e7' },
    { id: 'Z2 厨房', poly: [[0, 3300], [2400, 3300], [2400, 5000], [0, 5000]], fill: '#f0eee4' },
    { id: 'Z3 卫生间', poly: [[2400, 3300], [4000, 3300], [4000, 5000], [2400, 5000]], fill: '#eaeeef' },
    { id: 'Z4 卧室区', poly: [[4000, 2600], [6400, 2600], [6400, 5000], [4000, 5000]], fill: '#f4f1e7' },
  ],
  doors: [
    { name: '入户门 900', a: [5400, 0], b: [6300, 0], normallyOpen: true },
    { name: '卫生间门 700', a: [2900, 3300], b: [3600, 3300], normallyOpen: true },
  ],
  windows: [{ name: '南窗 1200', a: [600, 0], b: [1800, 0] }],
  // 家具：rect = 实体外轮廓；walk = 有效落脚面（默认与 rect 相同）
  furn: [
    { id: 'B1 床', x1: 4400, z1: 3300, x2: 6400, z2: 4800, top: 500, cases: 'B·C' },
    { id: 'B2 沙发', x1: 2200, z1: 1800, x2: 3800, z2: 2600, top: 420, cases: 'B·C' },
    { id: 'B3 茶几', x1: 2400, z1: 900, x2: 3400, z2: 1400, top: 420, cases: 'B·C' },
    { id: 'B4 书桌', x1: 600, z1: 400, x2: 1800, z2: 1000, top: 750, cases: 'B·C' },
    { id: 'B5 餐桌', x1: 1300, z1: 2500, x2: 2100, z2: 3300, top: 750, cases: 'B·C' },
    { id: 'B6 电视柜', x1: 2200, z1: 0, x2: 4000, z2: 400, top: 450, cases: 'B·C' },
    { id: 'B7 五斗柜', x1: 5400, z1: 2600, x2: 6200, z2: 3050, top: 900, cases: 'B·C' },
    { id: 'B8 厨房台面', x1: 0, z1: 4400, x2: 2400, z2: 5000, top: 880, cases: 'B·C' },
    { id: 'B9 猫爬架顶', x1: 0, z1: 0, x2: 400, z2: 400, top: 1500, cases: 'B·C', tower: true },
    { id: 'B10 洗衣机', x1: 3200, z1: 4300, x2: 3800, z2: 4900, top: 850, cases: 'B·C' },
    { id: 'C11 冰箱顶', x1: 1700, z1: 3700, x2: 2400, z2: 4400, top: 1800, cases: 'C' },
    { id: 'C12 衣柜顶', x1: 4100, z1: 2600, x2: 5300, z2: 3200, top: 2200, cases: 'C' },
    { id: 'C13 飘窗台', x1: 6400, z1: 3300, x2: 7000, z2: 4800, top: 450, cases: 'C', outside: true },
  ],
  sources: [
    { id: '洗衣机', p: [3500, 4600] },
    { id: '油烟机', p: [1200, 4700] },
  ],
  resources: [
    { id: '食盆', p: [3900, 2950], type: 'FOOD' },
    { id: '水碗', p: [3700, 2950], type: 'WATER' },
    { id: '砂盆', p: [2700, 2950], type: 'LITTER', size: 500 },
    { id: '猫窝', p: [2000, 2200], type: 'REST' },
  ],
  after: [
    { id: '砂盆', from: [2700, 2950], to: [2750, 4500], size: 500, step: 'Step 1' },
    { id: '水碗', from: [3700, 2950], to: [4900, 2200], size: 0, step: 'Step 2' },
  ],
  flows: [
    { name: '玄关→厨房 6/h', pts: [[5900, 700], [4400, 1300], [2400, 1650], [1200, 1900], [1000, 3400], [900, 4300]] },
    { name: '起居→卫生间 3/h', pts: [[4400, 1300], [3950, 2600], [3500, 3300]] },
  ],
};

function sheetBC() {
  const W = 1240, H = 830;
  const el = [];
  const push = (s) => el.push(s);
  const o = [150, 700], s = 0.088;
  const P = view(o, s, true);
  const X = (mm) => P(mm, 0)[0];
  const Y = (mm) => P(0, mm)[1];
  const R = (x1, z1, x2, z2, opt) => rect(X(x1), Y(z2), X(x2) - X(x1), Y(z1) - Y(z2), opt);

  push(tx(150, 46, '病例 B / C · 32㎡ 一居室 — 平面（同一套几何，共用）', { size: 19, weight: '700', mono: false }));
  push(tx(150, 68, 'B 只讲资源分离，C 加标「仅 C」的三件讲全局。原点 = 房间西南角地面点，x 向东，z 向北。', { size: 11, fill: DIM, mono: false }));

  // 分区底色
  for (const z of BC.zones) {
    push(`<polygon points="${z.poly.map(([a, b]) => `${X(a)},${Y(b)}`).join(' ')}" fill="${z.fill}" stroke="none"/>`);
  }
  // 分区边界（细虚线）
  for (const z of BC.zones) {
    push(`<polygon points="${z.poly.map(([a, b]) => `${X(a)},${Y(b)}`).join(' ')}" fill="none" stroke="#c9c5b6" stroke-width="0.8" stroke-dasharray="6 4"/>`);
  }

  // 外墙（200 厚）—— 注意 rect 的 h 是向下为正，竖墙要用 Y(顶) 作起点
  const W2 = 200;
  push(rect(X(0) - W2 * s, Y(BC.room.d) - W2 * s, (BC.room.w + 2 * W2) * s, W2 * s, { fill: 'url(#hatch)', stroke: WALL, sw: 1 }));
  push(rect(X(0) - W2 * s, Y(BC.room.d), W2 * s, BC.room.d * s, { fill: 'url(#hatch)', stroke: WALL, sw: 1 }));
  push(rect(X(BC.room.w), Y(BC.room.d), W2 * s, BC.room.d * s, { fill: 'url(#hatch)', stroke: WALL, sw: 1 }));
  push(rect(X(0) - W2 * s, Y(0), (BC.room.w + 2 * W2) * s, W2 * s, { fill: 'url(#hatch)', stroke: WALL, sw: 1 }));

  // 内墙（卫生间 100 厚 + 卧室/卫隔墙），带门洞
  const Wi = 100;
  const iw = '#d9d5c8';
  push(rect(X(2400), Y(5000), Wi * s, 1600 * s, { fill: iw, stroke: WALL, sw: 0.9 }));            // 卫·西墙
  push(rect(X(4000), Y(5000), Wi * s, 1700 * s, { fill: iw, stroke: WALL, sw: 0.9 }));            // 卫/卧 隔墙
  push(rect(X(2400), Y(3400), Wi * s, Wi * s, { fill: iw, stroke: WALL, sw: 0.9 }));               // 卫·南墙 西段
  push(rect(X(3600), Y(3400), 400 * s, Wi * s, { fill: iw, stroke: WALL, sw: 0.9 }));             // 卫·南墙 东段（门洞 2900..3600）

  // 门窗开口（用底色“挖”出来）
  const cut = (a, b) => {
    push(rect(X(a[0]), Y(a[1]) - W2 * s, X(b[0]) - X(a[0]), W2 * s, { fill: PAPER, stroke: 'none' }));
  };
  for (const d of BC.doors) cut(d.a, d.b);
  for (const w of BC.windows) {
    cut(w.a, w.b);
    push(ln(X(w.a[0]), Y(0), X(w.b[0]), Y(0), { stroke: '#4a7a86', sw: 1.6 }));
    push(ln(X(w.a[0]), Y(0) - W2 * s, X(w.b[0]), Y(0) - W2 * s, { stroke: '#4a7a86', sw: 1.6 }));
  }
  // 门扇 + 开启弧
  const swing = (hx, hz, len, dir, label) => {
    const ex = dir === 'e' ? hx + len : hx - len;
    push(`<path d="M ${X(hx)} ${Y(hz)} A ${len * s} ${len * s} 0 0 ${dir === 'e' ? 0 : 1} ${X(ex)} ${Y(hz - len)}" fill="none" stroke="${DIM}" stroke-width="0.8" stroke-dasharray="4 3"/>`);
    push(ln(X(hx), Y(hz), X(ex), Y(hz - len), { stroke: INK, sw: 1.1 }));
    push(tx(X((hx + ex) / 2), Y(hz) + 12, label, { size: 8.5, fill: DIM, anchor: 'middle', mono: false }));
  };
  swing(5400, 0, 900, 'e', '入户门 900 · 常开');
  swing(2900, 3300, 700, 'e', '卫生间门 700 · 常开');

  // 家具
  for (const f of BC.furn) {
    const onlyC = f.cases === 'C';
    push(R(f.x1, f.z1, f.x2, f.z2, {
      fill: onlyC ? 'url(#ghost)' : WALK_FILL,
      stroke: onlyC ? GHOST : INK,
      sw: onlyC ? 1.1 : 1.3,
      dash: onlyC ? '6 4' : (f.outside ? '8 5' : undefined),
    }));
    const cx = (f.x1 + f.x2) / 2, cz = (f.z1 + f.z2) / 2;
    push(tx(X(cx), Y(cz) - 3, f.id.replace(/^[BC]\d+ /, ''), { size: 8.5, anchor: 'middle', mono: false, fill: onlyC ? DIM : INK }));
    push(tx(X(cx), Y(cz) + 9, String(f.top), { size: 8.5, anchor: 'middle', fill: onlyC ? GHOST : WALK_LINE }));
  }

  // 猫爬架分层（同一 footprint 的 4 层）
  const tw = BC.furn.find((f) => f.tower);
  [400, 750, 1100, 1500].forEach((lv, i) => {
    const inset = 0;
    push(R(tw.x1 + inset + i * 4, tw.z1 + inset + i * 4, tw.x2 - i * 4, tw.z2 - i * 4,
      { fill: 'none', stroke: '#8a6d2a', sw: 0.8, dash: '3 2' }));
  });
  // 引出线走 x=200 竖线上提，绕开书桌（x≥600），再横折到空处
  push(ln(X(200), Y(400), X(200), Y(2300), { stroke: '#8a6d2a', sw: 0.8 }));
  push(ln(X(200), Y(2300), X(450), Y(2300), { stroke: '#8a6d2a', sw: 0.8 }));
  push(tx(X(470), Y(2300) + 3, '爬架 4 层 400×400', { size: 8.5, fill: '#8a6d2a', mono: false }));

  // 资源点
  for (const r of BC.resources) {
    const rad = (r.size ? r.size / 2 : 90) * s;
    push(`<circle cx="${X(r.p[0])}" cy="${Y(r.p[1])}" r="${Math.max(rad, 4)}" fill="#fff" stroke="${BAD}" stroke-width="1.4"/>`);
    push(tx(X(r.p[0]), Y(r.p[1]) + 3, r.id[0], { size: 8, anchor: 'middle', fill: BAD, mono: false }));
    push(tx(X(r.p[0]) + (rad + 4), Y(r.p[1]) + 3, r.id, { size: 9, fill: BAD, mono: false }));
  }

  // 资源距离（红线）
  const fd = BC.resources.find((r) => r.id === '食盆').p;
  const lit = BC.resources.find((r) => r.id === '砂盆').p;
  const wa = BC.resources.find((r) => r.id === '水碗').p;
  push(ln(X(lit[0]), Y(lit[1]) - 26, X(fd[0]), Y(fd[1]) - 26, { stroke: BAD, sw: 0.9, dash: '5 3' }));
  push(tx(X((lit[0] + fd[0]) / 2), Y(lit[1]) - 32, '食砂 1200 < 1500', { size: 9.5, fill: BAD, anchor: 'middle', mono: false }));
  push(ln(X(fd[0]), Y(fd[1]) + 20, X(wa[0]), Y(wa[1]) + 20, { stroke: BAD, sw: 0.9, dash: '5 3' }));
  push(tx(X((fd[0] + wa[0]) / 2), Y(fd[1]) + 34, '食水 200 < 1000', { size: 9, fill: BAD, anchor: 'middle', mono: false }));

  // 人流动线
  for (const fl of BC.flows) {
    const d = fl.pts.map((p, i) => `${i ? 'L' : 'M'} ${X(p[0])} ${Y(p[1])}`).join(' ');
    push(`<path d="${d}" fill="none" stroke="#3c5f7a" stroke-width="2" stroke-dasharray="9 5" opacity="0.85"/>`);
    const last = fl.pts[fl.pts.length - 1];
    push(tx(X(last[0]) + 8, Y(last[1]) - 6, fl.name, { size: 9, fill: '#3c5f7a', mono: false }));
  }

  // 改造后（虚线圆 + 箭头）
  for (const a of BC.after) {
    const rad = (a.size ? a.size / 2 : 90) * s;
    push(`<circle cx="${X(a.to[0])}" cy="${Y(a.to[1])}" r="${Math.max(rad, 5)}" fill="none" stroke="${GOOD}" stroke-width="1.5" stroke-dasharray="5 3"/>`);
    push(`<path d="M ${X(a.from[0])} ${Y(a.from[1])} Q ${X((a.from[0] + a.to[0]) / 2) + 40} ${Y((a.from[1] + a.to[1]) / 2)} ${X(a.to[0])} ${Y(a.to[1])}" fill="none" stroke="${GOOD}" stroke-width="1.2" stroke-dasharray="6 4" marker-end="url(#ar)"/>`);
    push(tx(X(a.to[0]) + 8, Y(a.to[1]) + 14, `${a.step} → ${a.id}`, { size: 9, fill: GOOD, mono: false }));
  }

  // 噪声源
  for (const s of BC.sources) {
    const px = X(s.p[0]), py = Y(s.p[1]);
    push(`<circle cx="${px}" cy="${py}" r="9" fill="none" stroke="#6b5687" stroke-width="1.2" stroke-dasharray="2 2"/>`);
    push(tx(px, py - 13, s.id + ' 噪', { size: 9, fill: '#6b5687', anchor: 'middle', mono: false }));
  }

  // 尺寸链
  push(dimH(X(0), X(4000), Y(0) + 36, '4000'));
  push(dimH(X(4000), X(6600), Y(0) + 36, '2400'));
  push(dimH(X(0), X(BC.room.w), Y(0) + 60, '6400'));
  push(dimV(Y(0), Y(2600), X(0) - 24, '2600'));
  push(dimV(Y(2600), Y(3300), X(0) - 24, '700'));
  push(dimV(Y(3300), Y(5000), X(0) - 24, '1700'));
  push(dimV(Y(0), Y(BC.room.d), X(0) - 48, '5000'));

  // 分区标注（都放在各自分区的空角，anchor=start 便于控宽）
  push(tx(X(180), Y(3050), '起居 19.44㎡', { size: 10, fill: '#8a8672', mono: false }));
  push(tx(X(150), Y(4250), '厨房 4.08㎡', { size: 10, fill: '#8a8672', mono: false }));
  push(tx(X(2500), Y(3450), '卫生间 2.72㎡ · 无窗', { size: 10, fill: '#8a8672', mono: false }));
  push(tx(X(4150), Y(4900), '卧室区 5.76㎡', { size: 10, fill: '#8a8672', mono: false }));

  // 指北 + 比例尺（移到底部空白带，不再压图签）
  push(`<g><path d="M 700 776 L 706 798 L 700 793 L 694 798 z" fill="${INK}"/>${tx(700, 770, 'N', { size: 10, anchor: 'middle' })}</g>`);
  const sb = 1000 * s;
  push(ln(170, 790, 170 + sb, 790, { stroke: INK, sw: 1.2 }));
  push(ln(170, 786, 170, 794, { stroke: INK, sw: 1.2 }));
  push(ln(170 + sb, 786, 170 + sb, 794, { stroke: INK, sw: 1.2 }));
  push(tx(170 + sb / 2, 806, '1000 mm', { size: 9, anchor: 'middle' }));

  /* —— 右栏 —— */
  const rx = 762, ry = 140;
  const L = (i, t, opt = {}) => push(tx(rx, ry + i * 16.5, t, { size: 10, mono: false, ...opt }));
  push(rect(rx - 12, ry - 26, 466, 580, { fill: '#fff', stroke: '#ddd9cc', sw: 1 }));
  L(0, '读图要点', { weight: '700', size: 11 });
  L(1.9, '· 实线矩形 = 实体外轮廓；黄色斜纹 = 有效落脚面', { fill: DIM });
  L(3.4, '· 虚线 + 灰斜纹 = 仅病例 C 才有的三件', { fill: DIM });
  L(5.2, '  B 有 10 项（含洗衣机），C 再加 3 项', { size: 9, fill: DIM });
  L(7.2, '· 猫爬架是同一 footprint 的四层', { fill: DIM });
  L(8.7, '  400 / 750 / 1100 / 1500，层间 350 ≤ 900、间隙 0', { size: 9, fill: DIM });
  L(10.2, '  → 视为连通。这是「攀爬」的建模约定，不是跳跃', { size: 9, fill: DIM });
  L(12.2, '· 衣柜顶 2200 为什么判不可达', { fill: BAD });
  L(13.7, '  距爬架顶（200,200）水平约 3900 ≫ 间隙限 600', { size: 9, fill: DIM });
  L(15.2, '  2200 > 900 且无中间踏板 → 到不了', { size: 9, fill: DIM });
  L(16.7, '  → 触发「y>1200 且不可达」−4', { size: 9, fill: DIM });
  L(18.2, '· 冰箱顶 1800 是卡边案例（差 20mm）', { fill: DIM });
  L(19.7, '  台面 880 + 上跳 900 = 1780 < 1800，差 20 上不去', { size: 9, fill: DIM });
  L(22.0, '· 改造是两步，不是一步', { fill: GOOD });
  L(23.5, '  Step 1 砂盆→卫生间(2750,4500)：食砂 1930 ✓', { size: 9, fill: DIM });
  L(25.0, '  但食水仍 200 → 资源分离 7 → 17，不是 20', { size: 9, fill: BAD });
  L(26.5, '  Step 2 水碗→(4900,2200)：食水 1250 ✓', { size: 9, fill: DIM });
  L(28.0, '  → 7 → 17 → 20。A01 审计这条抓对了', { size: 9, fill: GOOD });
  L(30.2, '· 两个门都标了「常开」', { fill: DIM });
  L(31.7, '  若卫生间门常闭，Step 1 整体失效——', { size: 9, fill: DIM });
  L(33.2, '  这是处方有效性的前提，不是评分项', { size: 9, fill: DIM });

  /* —— 图签 —— */
  push(rect(762, 702, 454, 62, { fill: '#fff', stroke: INK, sw: 1 }));
  push(tx(772, 720, 'Whisker 25 · 病例 B/C 平面', { size: 10, weight: '700', mono: false }));
  push(tx(772, 736, '单位 mm ｜ 原点=西南地面角 ｜ 外墙 200 厚（示意）', { size: 9, fill: DIM, mono: false }));
  push(tx(772, 752, 'v1.0 ｜ 2026-11-26 ｜ 与 case-a 同一数据源', { size: 9, fill: DIM, mono: false }));

  return `<svg xmlns="http://www.w3.org/2000/svg" width="${W}" height="${H}" viewBox="0 0 ${W} ${H}">
<rect width="${W}" height="${H}" fill="${PAPER}"/>${defs()}
${el.join('\n')}
</svg>`;
}

/* ═════════════════ 坐标表 ═════════════════ */

function coordTable() {
  const L = [];
  L.push('# 病例坐标表（由图直接生成，勿手改）');
  L.push('');
  L.push('> 由 `node tools/draw-cases.mjs` 生成。**图纸与本表同源**，`case-*.svg` 里的每个数字都来自下面的数据。');
  L.push('> 单位 **mm**。原点 = 房间西南（左下）角地面点，**x 向东**，**z 向北**，y 向上。');
  L.push('> 生成时间：' + new Date().toISOString().slice(0, 10));
  L.push('');
  L.push('## 病例 A · 窗墙（立面 + 剖面 A-A）');
  L.push('');
  L.push('房间 x 0..4600 · z 0..3200 · 层高 2800（E3）。**z = 0 是窗墙**，x 沿墙向右。');
  L.push('');
  L.push('| 构件 | x 范围 | z 范围 | 顶面标高 | 说明 |');
  L.push('|---|---|---|---|---|');
  L.push(`| 窗洞 | ${A.window.x1}..${A.window.x2} | 墙内 | ${A.window.y1}..${A.window.y2} | 宽 1700、高 1250 |`);
  L.push(`| 窗台（台板） | ${A.sill.x1}..${A.sill.x2} | ${A.sill.z1}..${A.sill.z2} | ${A.sill.top} | 台板深 400，板厚 ${A.sill.slab} |`);
  L.push(`| 窗台（**有效落脚面**） | ${A.sill.x1}..${A.sill.x2} | ${A.sill.usableZ1}..${A.sill.z2} | ${A.sill.top} | **${A.sill.z2 - A.sill.usableZ1} 深**：扣掉窗框 60。进算法的 footprint 用这一行 |`);
  L.push(`| 高柜顶 | ${A.cab.x1}..${A.cab.x2} | ${A.cab.z1}..${A.cab.z2} | ${A.cab.top} | 与窗台 x 相接（gap 0），高差 600 |`);
  L.push(`| 沙发坐面 | ${A.sofa.x1}..${A.sofa.x2} | ${A.sofa.z1}..${A.sofa.z2} | ${A.sofa.top} | 与窗台最近边距 **1200** |`);
  L.push(`| 处方踏板 | ${A.step.x1}..${A.step.x2} | ${A.step.z1}..${A.step.z2} | ${A.step.top} | 投影 ${A.step.z2 - A.step.z1}；距沙发 400、距窗台 450 |`);
  L.push('');
  L.push('**剖面 A-A 切于 x = 3050**：切到窗台与沙发（x 重叠段 3000..3150），**切不到高柜**（高柜 x 从 3150 起）。');
  L.push('所以图的读法是：**立面看并排关系，剖面看进深关系**，两件事不在同一平面，不能合成一张视图。');
  L.push('');
  L.push('**已复核**：A_total = 1.28 + 0.578 + 0.600 = 2.458㎡；R_trip 0.5208；Cov 0.1670；');
  L.push('raw = 25×(0.45×0.5208 + 0.20×1.0 + 0.35×1.0) = 19.61；扣 −4（不可达高分）+ −3（窗台不在 A_trip）= **12.6**。');
  L.push('（`R_trip < 0.2` 那条 **不触发**，0.5208 大于 0.2——上一轮我一度按 −10 算成 9.6，是错的。）');
  L.push('');
  L.push('## 病例 B / C · 平面');
  L.push('');
  L.push('房间 6400 × 5000 = 32.00㎡。外墙按 200 厚示意，坐标指**室内净边**。');
  L.push('');
  L.push('### 分区');
  L.push('');
  L.push('| ID | 名称 | 多边形（x,z 顶点） | 面积 |');
  L.push('|---|---|---|---|');
  for (const z of BC.zones) {
    const a = polyArea(z.poly) / 1e6;
    L.push(`| ${z.id.split(' ')[0]} | ${z.id.split(' ')[1]} | ${z.poly.map((p) => `(${p[0]},${p[1]})`).join(' ')} | ${a.toFixed(2)}㎡ |`);
  }
  L.push('');
  L.push('### 门 / 窗');
  L.push('');
  L.push('| 名称 | 洞口起 | 洞口止 | 平时状态 |');
  L.push('|---|---|---|---|');
  for (const d of BC.doors) L.push(`| ${d.name} | (${d.a[0]},${d.a[1]}) | (${d.b[0]},${d.b[1]}) | ${d.normallyOpen ? '**常开**' : '常闭'} |`);
  for (const w of BC.windows) L.push(`| ${w.name} | (${w.a[0]},${w.a[1]}) | (${w.b[0]},${w.b[1]}) | — |`);
  L.push('');
  L.push('> **门的状态是处方的前提**：Step 1 把砂盆搬进卫生间，若那扇门平时关着，处方整体失效，但报告仍会显示分数变好。');
  L.push('');
  L.push('### 家具（外轮廓 = 有效落脚面，猫爬架除外）');
  L.push('');
  L.push('| ID | x 范围 | z 范围 | 台面高 | 面积 | 适用 |');
  L.push('|---|---|---|---|---|---|');
  let totB = 0, totC = 0;
  for (const f of BC.furn) {
    const a = (f.x2 - f.x1) * (f.z2 - f.z1) / 1e6;
    if (f.cases === 'C') totC += a; else totB += a;
    L.push(`| ${f.id} | ${f.x1}..${f.x2} | ${f.z1}..${f.z2} | ${f.top} | ${a.toFixed(3)}㎡ | ${f.cases} |`);
  }
  L.push('');
  L.push(`- **B 的平台总面积 ${totB.toFixed(2)}㎡**（10 项，含洗衣机 0.36㎡）。A01 审计给的 8.82 是原 9 件的值，加洗衣机后为 ${totB.toFixed(2)}。`);
  L.push(`- **C 再加 3 件 → ${(totB + totC).toFixed(2)}㎡**。`);
  L.push(`- 猫爬架按 4 层同 footprint 计，但**面积只算一次**（0.16㎡），否则会重复计面积。`);
  L.push('');
  L.push('### 资源点（改造前）');
  L.push('');
  L.push('| ID | 中心 (x,z) | 距食盆 | 判定 |');
  L.push('|---|---|---|---|');
  for (const r of BC.resources) {
    const d = BC.resources.find((q) => q.id === '食盆').p;
    const dd = Math.hypot(r.p[0] - d[0], r.p[1] - d[1]).toFixed(0);
    let v = '—';
    if (r.id === '砂盆') v = `−4（< 1500）+ −6（同房间）`;
    if (r.id === '水碗') v = `−3（< 1000）`;
    L.push(`| ${r.id} | (${r.p[0]},${r.p[1]}) | ${r.id === '食盆' ? 0 : dd} | ${v} |`);
  }
  L.push('');
  L.push('> **两处修正**（A01 审计逼出来的）：');
  L.push('> ① 原表资源点 z=4900，而房间 z 只到 5000 —— 砂盆 500 深，**越墙 150mm**。');
  L.push('> ② 原砂盆 (1800,2900) 落在餐桌矩形内 —— **家具穿模**。已把猫的四件整体移到沙发北侧的空带（z≈2950）。');
  L.push('> 复核：食砂 = |3900−2700| = **1200** ✓；食水 = |3900−3700| = **200** ✓。');
  L.push('');
  L.push('### 改造后');
  L.push('');
  L.push('| 步骤 | 对象 | 原位置 | 新位置 | 关键距离 | 结果 |');
  L.push('|---|---|---|---|---|---|');
  L.push('| Step 1 | 砂盆 | (2700,2950) | (2750,4500) | 距食盆 **1930** ≥1500 ✓ | 资源分离 **7 → 17** |');
  L.push('| Step 2 | 水碗 | (3700,2950) | (4900,2200) | 距食盆 **1250** ≥1000 ✓ | 资源分离 **17 → 20** |');
  L.push('');
  L.push('> **审计矛盾一已确认并修正**：只挪砂盆到不了 20。因为食水距离一直是 200，无论如何都扣 −3，天花板是 17。');
  L.push('> 所以处方必须写成两步。这一步错在原文档把它写成了"7 → 20 一步到位"，会当场被评审算出来。');
  L.push('');
  L.push('### 人流动线');
  L.push('');
  for (const f of BC.flows) {
    L.push(`- **${f.name}**：${f.pts.map((p) => `(${p[0]},${p[1]})`).join(' → ')}`);
  }
  L.push('');
  L.push('> 玄关在东南、厨房在西北，**必经起居中部**。这是户型几何决定的，不是我挑的"最堵的地方"，评审可以自己在图上画一遍。');
  return L.join('\n');
}

const polyArea = (p) => {
  let a = 0;
  for (let i = 0; i < p.length; i++) {
    const [x1, y1] = p[i], [x2, y2] = p[(i + 1) % p.length];
    a += x1 * y2 - x2 * y1;
  }
  return Math.abs(a / 2);
};

/* ═════════════════ 自检 ═════════════════ */

function checkData() {
  const errs = [], warns = [];
  const R = BC.room;
  // 1) 家具互不穿模
  for (let i = 0; i < BC.furn.length; i++) {
    for (let j = i + 1; j < BC.furn.length; j++) {
      const a = BC.furn[i], b = BC.furn[j];
      // 漂窗在室外，跳过与室内件的比对
      if (a.outside || b.outside) continue;
      const ox = Math.min(a.x2, b.x2) - Math.max(a.x1, b.x1);
      const oz = Math.min(a.z2, b.z2) - Math.max(a.z1, b.z1);
      if (ox > 0 && oz > 0) errs.push(`家具穿模：${a.id} × ${b.id}（重叠 ${ox}×${oz}）`);
    }
  }
  // 2) 家具在室内
  for (const f of BC.furn) {
    if (f.outside) continue;
    if (f.x1 < 0 || f.z1 < 0 || f.x2 > R.w || f.z2 > R.d)
      errs.push(`家具越墙：${f.id} (${f.x1},${f.z1})-(${f.x2},${f.z2})`);
  }
  // 3) 资源点：在室内、不压家具
  for (const r of BC.resources) {
    const half = (r.size ?? 180) / 2;
    const box = { x1: r.p[0] - half, x2: r.p[0] + half, z1: r.p[1] - half, z2: r.p[1] + half };
    if (box.x1 < 0 || box.z1 < 0 || box.x2 > R.w || box.z2 > R.d)
      errs.push(`资源点越墙：${r.id} (${r.p})`);
    for (const f of BC.furn) {
      if (f.outside) continue;
      const ox = Math.min(box.x2, f.x2) - Math.max(box.x1, f.x1);
      const oz = Math.min(box.z2, f.z2) - Math.max(box.z1, f.z1);
      if (ox > 0 && oz > 0) errs.push(`资源点压家具：${r.id} × ${f.id}（重叠 ${ox}×${oz}）`);
    }
  }
  // 4) 改造后位置同样检查
  for (const a of BC.after) {
    const half = (a.size || 180) / 2;
    const box = { x1: a.to[0] - half, x2: a.to[0] + half, z1: a.to[1] - half, z2: a.to[1] + half };
    if (box.x1 < 0 || box.z1 < 0 || box.x2 > R.w || box.z2 > R.d)
      errs.push(`改造后越墙：${a.id} (${a.to})`);
    for (const f of BC.furn) {
      if (f.outside) continue;
      const ox = Math.min(box.x2, f.x2) - Math.max(box.x1, f.x1);
      const oz = Math.min(box.z2, f.z2) - Math.max(box.z1, f.z1);
      if (ox > 0 && oz > 0) errs.push(`改造后压家具：${a.id} → ${f.id}（重叠 ${ox}×${oz}）`);
    }
  }
  // 5) 动线不应穿过家具（沙发/茶几/餐桌/床/电视柜这些"实心"的）
  const solid = BC.furn.filter((f) => ['B1 床', 'B2 沙发', 'B3 茶几', 'B5 餐桌', 'B6 电视柜'].includes(f.id));
  for (const fl of BC.flows) {
    for (let i = 0; i < fl.pts.length - 1; i++) {
      const [x1, z1] = fl.pts[i], [x2, z2] = fl.pts[i + 1];
      for (const f of solid) {
        for (let t = 0; t <= 1; t += 0.02) {
          const px = x1 + (x2 - x1) * t, pz = z1 + (z2 - z1) * t;
          if (px > f.x1 && px < f.x2 && pz > f.z1 && pz < f.z2) {
            errs.push(`动线穿家具：${fl.name} 第 ${i + 1} 段 穿过 ${f.id}`);
            break;
          }
        }
      }
    }
  }
  // 6) 猫的跳距复核（只用 B/C 公共件 + 资源）
  const up = 900, down = 1800, gapUp = 600, gapDown = 1000;
  const gapOf = (a, b) => {
    const dx = Math.max(0, Math.max(a.x1, b.x1) - Math.min(a.x2, b.x2));
    const dz = Math.max(0, Math.max(a.z1, b.z1) - Math.min(a.z2, b.z2));
    return Math.hypot(dx, dz);
  };
  const ps = BC.furn.filter((f) => !f.outside);
  const edge = (a, b) => {
    const dy = b.top - a.top, g = gapOf(a, b);
    if (Math.abs(dy) <= 300) return g <= 1500;
    if (dy > 0) return dy <= up && g <= gapUp;
    return -dy <= down && g <= gapDown;
  };
  // 从地面出发
  const reach = new Set(ps.filter((p) => p.top <= up).map((p) => p.id));
  let changed = true;
  while (changed) {
    changed = false;
    for (const a of ps) if (reach.has(a.id)) for (const b of ps) {
      if (!reach.has(b.id) && edge(a, b)) { reach.add(b.id); changed = true; }
    }
  }
  const unreach = ps.filter((p) => !reach.has(p.id));
  if (unreach.length) warns.push(`不可达平台：${unreach.map((p) => `${p.id}(${p.top})`).join('、')}`);
  return { errs, warns };
}

function checkSvg(svg, W, H, name) {
  const out = [];
  const num = (s, k) => {
    const m = new RegExp(k + '="(-?[\\d.]+)"').exec(s);
    return m ? parseFloat(m[1]) : null;
  };
  // rect / line 越界
  for (const m of svg.matchAll(/<rect\b[^>]*>/g)) {
    const x = num(m[0], 'x'), y = num(m[0], 'y'), w = num(m[0], 'width'), h = num(m[0], 'height');
    if (x == null || y == null) continue;
    if (x < -1 || y < -1 || x + w > W + 1 || y + h > H + 1)
      out.push(`${name}: rect 越界 (${x},${y},${w?.toFixed(0)},${h?.toFixed(0)})`);
  }
  for (const m of svg.matchAll(/<line\b[^>]*>/g)) {
    const x1 = num(m[0], 'x1'), y1 = num(m[0], 'y1'), x2 = num(m[0], 'x2'), y2 = num(m[0], 'y2');
    if ([x1, y1, x2, y2].some((v) => v == null)) continue;
    if (Math.min(x1, x2) < -1 || Math.min(y1, y2) < -1 || Math.max(x1, x2) > W + 1 || Math.max(y1, y2) > H + 1)
      out.push(`${name}: line 越界 (${x1?.toFixed(0)},${y1?.toFixed(0)})→(${x2?.toFixed(0)},${y2?.toFixed(0)})`);
  }
  // text 越界（按 CJK 估宽）
  for (const m of svg.matchAll(/<text\b([^>]*)>([^<]*)<\/text>/g)) {
    const attrs = m[1], s = m[2];
    const x = num(attrs, 'x'), y = num(attrs, 'y'), size = num(attrs, 'font-size') ?? 11;
    const anchor = /text-anchor="(\w+)"/.exec(attrs)?.[1] ?? 'start';
    const rot = /rotate\((-?[\d.]+)/.exec(attrs);
    const cjk = (s.match(/[\u4e00-\u9fa5\u3000-\u303f\uff00-\uffef]/g) || []).length;
    const wpx = cjk * size + (s.length - cjk) * size * 0.62;
    if (rot) { // 旋转 90°：按高度判越界
      if (y - wpx < -1 || y > H + 1) out.push(`${name}: 旋转文字越界 "${s.slice(0, 12)}"`);
      continue;
    }
    const x1 = anchor === 'middle' ? x - wpx / 2 : anchor === 'end' ? x - wpx : x;
    if (x1 < -1 || x1 + wpx > W + 1 || y < 6 || y > H - 2)
      out.push(`${name}: 文字越界 "${s.slice(0, 14)}" x=${x1.toFixed(0)}..${(x1 + wpx).toFixed(0)} y=${y}`);
  }
  return out;
}

/* ═════════════════ 输出 ═════════════════ */

fs.mkdirSync(OUT, { recursive: true });
const svgA = sheetA(), svgB = sheetBC();
fs.writeFileSync(path.join(OUT, 'case-a-window-section.svg'), svgA);
fs.writeFileSync(path.join(OUT, 'case-bc-plan.svg'), svgB);
fs.writeFileSync(path.join(OUT, '坐标表.md'), coordTable());

const { errs, warns } = checkData();
const svgErrs = [...checkSvg(svgA, 1420, 880, 'A'), ...checkSvg(svgB, 1240, 830, 'BC')];

console.log('\n—— 几何自检 ——');
if (!errs.length) console.log('  ✓ 无穿模 / 无越墙');
errs.forEach((e) => console.log('  ✗ ' + e));
warns.forEach((w) => console.log('  ! ' + w));

console.log('\n—— 版式自检 ——');
if (!svgErrs.length) console.log('  ✓ 所有元素在画布内');
svgErrs.slice(0, 20).forEach((e) => console.log('  ✗ ' + e));
if (svgErrs.length > 20) console.log(`  … 另有 ${svgErrs.length - 20} 条`);

console.log('\n输出：', fs.readdirSync(OUT).join(', '));
if (errs.length || svgErrs.length) process.exitCode = 1;
