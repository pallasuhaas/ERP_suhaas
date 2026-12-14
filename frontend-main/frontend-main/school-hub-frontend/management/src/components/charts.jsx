import { useState } from 'react'
import s from './charts.module.css'

// ── number formatting (Indian grouping) ──────────────────────────────────────
export const inr = n => n == null ? '—' : `${n < 0 ? '−' : ''}₹${Math.abs(Math.round(n)).toLocaleString('en-IN')}`
/** Axis ticks: exact to one decimal (12.5L stays 12.5L) so a tick never reads as a different value. */
export function inrAxis(n) {
  const t = x => x.toFixed(1).replace(/\.0$/, '')
  if (n >= 1e7) return `₹${t(n / 1e7)}Cr`
  if (n >= 1e5) return `₹${t(n / 1e5)}L`
  if (n >= 1e3) return `₹${t(n / 1e3)}K`
  return `₹${Math.round(n)}`
}
export function inrShort(n) {
  if (n == null) return '—'
  const a = Math.abs(n)
  const trim = x => x.replace(/\.0$/, '')
  if (a >= 1e7) return `₹${trim((n / 1e7).toFixed(a >= 1e8 ? 0 : 1))}Cr`
  if (a >= 1e5) return `₹${trim((n / 1e5).toFixed(a >= 1e6 ? 0 : 1))}L`
  if (a >= 1e3) return `₹${(n / 1e3).toFixed(0)}K`
  return `₹${Math.round(n)}`
}
export const pct = n => n == null ? '—' : `${(Math.round(n * 10) / 10).toLocaleString('en-IN')}%`

/** Round axis: a 1/2/2.5/5 step (1/2/5 for counts) giving ~5 intervals, top = first tick >= max. */
function niceTicks(max, integer = false) {
  if (!max || max <= 0) return { top: integer ? 4 : 1, ticks: integer ? [0, 1, 2, 3, 4] : [0, 0.25, 0.5, 0.75, 1] }
  const raw = max / 5, p = Math.pow(10, Math.floor(Math.log10(raw))), f = raw / p
  const mults = integer ? [1, 2, 5, 10] : [1, 2, 2.5, 5, 10]
  let step = mults.find(m => f <= m) * p
  if (integer) step = Math.max(1, Math.round(step))
  const top = Math.ceil(max / step) * step
  const ticks = []
  for (let v = 0; v <= top + step / 2; v += step) ticks.push(v)
  return { top, ticks }
}

function Tip({ tip }) {
  if (!tip) return null
  return (
    <div className={s.tip} style={{ left: tip.x, top: tip.y }} role="status">
      <div className={s.tipTitle}>{tip.title}</div>
      {tip.rows.map(([k, v]) => <div key={k} className={s.tipRow}><span>{k}</span><b>{v}</b></div>)}
    </div>
  )
}

export function Legend({ items }) {
  return (
    <div className={s.legend}>
      {items.map(i => (
        <span key={i.label} className={s.legendItem}>
          <span className={s.swatch} style={{ background: i.color }} />{i.label}
        </span>
      ))}
    </div>
  )
}

/**
 * Grouped vertical bars on one y-axis. data: [{label, dim?, values: {key: number}, extra?: [[k, v]]}]
 * series: [{key, label, color}] in fixed order. One axis, thin rounded bars, 2px gap, hover tooltip per group.
 */
export function GroupedBars({ data, series, height = 200, format = inrAxis, formatTip = inr, integer = false }) {
  const [tip, setTip] = useState(null)
  if (!data?.length) return <div className={`${s.root} ${s.empty}`}>No data for this period.</div>
  const { top: max, ticks: tickValues } = niceTicks(Math.max(...data.flatMap(d => series.map(x => d.values[x.key] || 0))), integer)
  const ticks = tickValues.map(v => v / max)
  const show = (e, d) => {
    const box = e.currentTarget.closest(`.${s.root}`).getBoundingClientRect()
    const r = e.currentTarget.getBoundingClientRect()
    const x = Math.min(r.left - box.left + r.width / 2 + 8, box.width - 170)
    setTip({ x, y: 4, title: d.label, rows: [...series.map(x => [x.label, formatTip(d.values[x.key] || 0)]), ...(d.extra || [])] })
  }
  return (
    <div className={s.root} onMouseLeave={() => setTip(null)}>
      <div className={s.plot} style={{ height }}>
        <div className={s.yAxis}>
          {ticks.map(t => <div key={t} className={s.yTick} style={{ bottom: `${t * 100}%` }}>{format(max * t)}</div>)}
        </div>
        <div className={s.area}>
          {ticks.slice(1).map(t => <div key={t} className={s.gridLine} style={{ bottom: `${t * 100}%` }} />)}
          <div className={s.groups}>
            {data.map(d => (
              <div key={d.label} className={s.group} tabIndex={0}
                aria-label={`${d.label}: ${series.map(x => `${x.label} ${formatTip(d.values[x.key] || 0)}`).join(', ')}`}
                onMouseEnter={e => show(e, d)} onFocus={e => show(e, d)} onBlur={() => setTip(null)}>
                {series.map(x => (
                  <div key={x.key} className={s.bar}
                    style={{ height: `${((d.values[x.key] || 0) / max) * 100}%`, background: x.color }} />
                ))}
              </div>
            ))}
          </div>
        </div>
      </div>
      <div className={s.xLabels}>
        {data.map(d => <div key={d.label} className={`${s.xLabel} ${d.dim ? s.futureLabel : ''}`}>{d.label}</div>)}
      </div>
      <Legend items={series.map(x => ({ label: x.label, color: x.color }))} />
      <Tip tip={tip} />
    </div>
  )
}

/** Ranked horizontal bars, one series, every bar direct-labelled. rows: [{label, value, sub?}] */
export function HBars({ rows, format = inr, color = 'var(--series-1)' }) {
  if (!rows?.length) return <div className={`${s.root} ${s.empty}`}>No data for this period.</div>
  const max = Math.max(...rows.map(r => r.value), 1)
  return (
    <div className={s.root}>
      {rows.map(r => (
        <div key={r.label} className={s.hRow} title={`${r.label}: ${format(r.value)}${r.sub ? ` (${r.sub})` : ''}`}>
          <span className={s.hLabel}>{r.label}</span>
          <div className={s.hTrack}><div className={s.hFill} style={{ width: `${(r.value / max) * 100}%`, background: color }} /></div>
          <span className={s.hValue}>{format(r.value)}{r.sub && <span className={s.hSub}>{r.sub}</span>}</span>
        </div>
      ))}
    </div>
  )
}

/**
 * Horizontal stacked bars against a capacity marker (e.g. boys + girls per grade vs seats).
 * rows: [{label, parts: {key: number}, capacity?: number, note?: string}]; series: [{key, label, color}].
 * All rows share one scale (max of total and capacity); the marker is a dark tick at the capacity.
 */
export function StackBars({ rows, series, unit = 'students' }) {
  if (!rows?.length) return <div className={`${s.root} ${s.empty}`}>No data for this period.</div>
  const totalOf = r => series.reduce((a, x) => a + (r.parts[x.key] || 0), 0)
  const max = Math.max(...rows.map(r => Math.max(totalOf(r), r.capacity || 0)), 1)
  return (
    <div className={s.root}>
      {rows.map(r => {
        const total = totalOf(r)
        const tip = `${r.label}: ${series.map(x => `${x.label} ${r.parts[x.key] || 0}`).join(', ')} · ${total} ${unit}${r.capacity ? ` of ${r.capacity} seats` : ''}`
        return (
          <div key={r.label} className={s.hRow} title={tip}>
            <span className={s.hLabel}>{r.label}</span>
            <div className={s.hTrack} style={{ position: 'relative', display: 'flex', gap: 2, background: 'transparent' }} role="img" aria-label={tip}>
              {series.map(x => (r.parts[x.key] || 0) > 0 && (
                <div key={x.key} style={{ width: `${((r.parts[x.key] || 0) / max) * 100}%`, background: x.color, borderRadius: 3 }} />
              ))}
              {r.capacity > 0 && <div style={{ position: 'absolute', left: `calc(${(r.capacity / max) * 100}% - 1px)`, top: -3, bottom: -3, width: 2, background: 'var(--ink)', borderRadius: 1 }} />}
            </div>
            <span className={s.hValue}>{r.capacity ? `${total} / ${r.capacity}` : total}{r.note && <span className={s.hSub}>{r.note}</span>}</span>
          </div>
        )
      })}
      <Legend items={[...series.map(x => ({ label: x.label, color: x.color })), ...(rows.some(r => r.capacity) ? [{ label: 'Capacity', color: 'var(--ink)' }] : [])]} />
    </div>
  )
}

/** Part-to-whole as one segmented bar (<= 6 parts). parts: [{label, value, color}] */
export function SegmentBar({ parts, empty = 'No payments recorded yet.' }) {
  const total = parts.reduce((a, p) => a + p.value, 0)
  if (!total) return <div className={`${s.root} ${s.empty}`}>{empty}</div>
  return (
    <div className={s.root}>
      <div className={s.seg} role="img" aria-label={parts.map(p => `${p.label} ${p.value}`).join(', ')}>
        {parts.filter(p => p.value > 0).map(p => {
          const share = (p.value / total) * 100
          return (
            <div key={p.label} className={s.segPart} style={{ flex: p.value, background: p.color, color: p.ink || '#fff' }}
              title={`${p.label}: ${p.value} (${share.toFixed(0)}%)`}>
              {share >= 12 && <span>{share.toFixed(0)}%</span>}
            </div>
          )
        })}
      </div>
      <Legend items={parts.map(p => ({ label: `${p.label} · ${p.value} (${((p.value / total) * 100).toFixed(0)}%)`, color: p.color }))} />
    </div>
  )
}

/**
 * Several series on ONE axis (e.g. cost per vehicle per month). Series in fixed categorical order, each line
 * direct-labelled at its last point (relief for low-contrast hues), crosshair tooltip lists every series.
 * labels: x labels; series: [{name, color, values: [number|null]}]
 */
export function MultiLine({ labels, series, height = 200, format = inrAxis, formatTip = inr, integer = false, endLabels = true }) {
  const right = endLabels ? 96 : 16   // room for the direct labels; without them the legend names the lines
  const [hover, setHover] = useState(null)
  if (!labels?.length || !series?.length) return <div className={`${s.root} ${s.empty}`}>No data for this period.</div>
  const { top: max, ticks } = niceTicks(Math.max(...series.flatMap(x => x.values.filter(v => v != null)), 1), integer)
  const n = labels.length
  const xOf = i => (n === 1 ? 50 : (i / (n - 1)) * 100)
  const yOf = v => 100 - (v / max) * 100
  const lastIdx = x => x.values.reduce((a, v, i) => (v != null ? i : a), -1)
  const move = e => {
    const r = e.currentTarget.getBoundingClientRect()
    setHover(Math.max(0, Math.min(n - 1, Math.round(((e.clientX - r.left) / r.width) * (n - 1)))))
  }
  return (
    <div className={s.root}>
      <div className={s.lineWrap} style={{ height, marginLeft: 52, marginRight: right }}>
        {ticks.map(v => (
          <div key={v}>
            <div className={s.gridLine} style={{ bottom: `${(v / max) * 100}%` }} />
            <div className={s.lineY} style={{ bottom: `${(v / max) * 100}%`, left: -52, width: 46 }}>{format(v)}</div>
          </div>
        ))}
        <svg className={s.lineSvg} viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
          {series.map(x => {
            const pts = x.values.map((v, i) => (v == null ? null : `${xOf(i)},${yOf(v)}`)).filter(Boolean)
            return <polyline key={x.name} points={pts.join(' ')} fill="none" stroke={x.color} strokeWidth="2"
              vectorEffect="non-scaling-stroke" strokeLinejoin="round" />
          })}
        </svg>
        {series.map(x => x.values.map((v, i) => v == null ? null : (
          <div key={x.name + i} className={s.dot} style={{ left: `${xOf(i)}%`, top: `${yOf(v)}%`, background: x.color }} />
        )))}
        {endLabels && (() => {
          // end labels, nudged apart (>= 14px) so close lines never overlap their names
          const ends = series.map(x => ({ x, i: lastIdx(x) })).filter(e => e.i >= 0)
            .map(e => ({ ...e, y: (yOf(e.x.values[e.i]) / 100) * height })).sort((a, b) => a.y - b.y)
          for (let k = 1; k < ends.length; k++) if (ends[k].y - ends[k - 1].y < 14) ends[k].y = ends[k - 1].y + 14
          return ends.map(({ x, i, y }) => (
            <div key={x.name} style={{ position: 'absolute', left: `calc(${xOf(i)}% + 8px)`, top: y,
              transform: 'translateY(-50%)', fontSize: 11, color: 'var(--ink-2)', whiteSpace: 'nowrap' }}>
              <span className={s.swatch} style={{ background: x.color, marginRight: 4, width: 8, height: 8 }} />{x.name}
            </div>
          ))
        })()}
        {hover != null && <div className={s.crosshair} style={{ left: `${xOf(hover)}%` }} />}
        <div className={s.lineHit} onMouseMove={move} onMouseLeave={() => setHover(null)} role="img"
          aria-label={series.map(x => `${x.name}: ${x.values.map((v, i) => `${labels[i]} ${v == null ? '—' : formatTip(v)}`).join(', ')}`).join('; ')} />
        {hover != null && <Tip tip={{ x: `min(calc(${xOf(hover)}% + 10px), calc(100% - 160px))`, y: 0, title: labels[hover],
          rows: series.map(x => [x.name, x.values[hover] == null ? '—' : formatTip(x.values[hover])]) }} />}
      </div>
      <div className={s.xLabels} style={{ marginLeft: 52, marginRight: right }}>
        {labels.map(l => <div key={l} className={s.xLabel}>{l.split(' ')[0]}</div>)}
      </div>
      <Legend items={series.map(x => ({ label: x.name, color: x.color }))} />
    </div>
  )
}

/** Change vs previous period, one bar per item around a zero line. Up = red pole, down = blue pole (cost: up is worse). */
export function DivergingBars({ rows, height = 190, upColor = '#e34948', downColor = '#2a78d6' }) {
  const [tip, setTip] = useState(null)
  const vals = rows.filter(r => r.value != null)
  if (!vals.length) return <div className={`${s.root} ${s.empty}`}>Not enough complete months to compare yet.</div>
  const lim = niceTicks(Math.max(...vals.map(r => Math.abs(r.value)), 1)).top
  const show = (e, r) => {
    const box = e.currentTarget.closest(`.${s.root}`).getBoundingClientRect(), b = e.currentTarget.getBoundingClientRect()
    setTip({ x: Math.min(b.left - box.left + b.width / 2 + 8, box.width - 170), y: 4, title: r.label, rows: r.tip || [['Change', `${r.value > 0 ? '+' : ''}${r.value}%`]] })
  }
  return (
    <div className={s.root} onMouseLeave={() => setTip(null)}>
      <div className={s.plot} style={{ height }}>
        <div className={s.yAxis}>
          {[lim, lim / 2, 0, -lim / 2, -lim].map(v => (
            <div key={v} className={s.yTick} style={{ bottom: `${((v + lim) / (2 * lim)) * 100}%` }}>{v > 0 ? '+' : ''}{Math.round(v)}%</div>
          ))}
        </div>
        <div className={s.area} style={{ borderBottom: 'none' }}>
          <div className={s.gridLine} style={{ bottom: '50%', background: 'var(--axis)' }} />
          <div className={s.groups} style={{ alignItems: 'stretch' }}>
            {rows.map(r => {
              const h = r.value == null ? 0 : (Math.abs(r.value) / lim) * 50
              return (
                <div key={r.label} className={s.group} style={{ position: 'relative', alignItems: 'stretch' }} tabIndex={0}
                  aria-label={`${r.label}: ${r.value == null ? 'no comparison' : `${r.value > 0 ? '+' : ''}${r.value}%`}`}
                  onMouseEnter={e => r.value != null && show(e, r)} onFocus={e => r.value != null && show(e, r)} onBlur={() => setTip(null)}>
                  {r.value != null && <div className={s.bar} style={{ position: 'absolute', left: '50%', transform: 'translateX(-50%)', width: '40%', maxWidth: 22,
                    height: `${h}%`, ...(r.value >= 0 ? { bottom: '50%', borderRadius: '4px 4px 0 0' } : { top: '50%', borderRadius: '0 0 4px 4px' }),
                    background: r.value >= 0 ? upColor : downColor }} />}
                </div>
              )
            })}
          </div>
        </div>
      </div>
      <div className={s.xLabels}>{rows.map(r => <div key={r.label} className={`${s.xLabel} ${r.value == null ? s.futureLabel : ''}`}>{r.label.split(' ')[0]}</div>)}</div>
      <Legend items={[{ label: 'Cost up vs previous month', color: upColor }, { label: 'Cost down', color: downColor }]} />
      <Tip tip={tip} />
    </div>
  )
}

/** Single-series line (counts) with crosshair + tooltip. points: [{label, value}]. shortLabels: show first word on the axis. */
export function LineChart({ points, height = 150, format = v => v, unit = '', valueLabel = 'Count', shortLabels = true }) {
  const [hover, setHover] = useState(null)
  if (!points?.length) return <div className={`${s.root} ${s.empty}`}>No data.</div>
  const { top: max, ticks: tickValues } = niceTicks(Math.max(...points.map(p => p.value), 1), true)
  const n = points.length
  const xOf = i => (n === 1 ? 50 : (i / (n - 1)) * 100)
  const yOf = v => 100 - (v / max) * 100
  const path = points.map((p, i) => `${i ? 'L' : 'M'}${xOf(i)},${yOf(p.value)}`).join(' ')
  const move = e => {
    const r = e.currentTarget.getBoundingClientRect()
    setHover(Math.max(0, Math.min(n - 1, Math.round(((e.clientX - r.left) / r.width) * (n - 1)))))
  }
  const h = hover != null ? points[hover] : null
  return (
    <div className={s.root}>
      <div className={s.lineWrap} style={{ height }}>
        {tickValues.map(v => (
          <div key={v}>
            <div className={s.gridLine} style={{ bottom: `${(v / max) * 100}%` }} />
            <div className={s.lineY} style={{ bottom: `${(v / max) * 100}%` }}>{format(v)}</div>
          </div>
        ))}
        <svg className={s.lineSvg} viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
          <path d={path} fill="none" stroke="var(--series-1)" strokeWidth="2" vectorEffect="non-scaling-stroke" strokeLinejoin="round" />
        </svg>
        {points.map((p, i) => <div key={p.label} className={s.dot} style={{ left: `${xOf(i)}%`, top: `${yOf(p.value)}%`, opacity: hover === i || p.value > 0 ? 1 : 0.35 }} />)}
        {h && <div className={s.crosshair} style={{ left: `${xOf(hover)}%` }} />}
        <div className={s.lineHit} onMouseMove={move} onMouseLeave={() => setHover(null)}
          aria-label={points.map(p => `${p.label} ${p.value}${unit}`).join(', ')} role="img" />
        {h && <Tip tip={{ x: `min(calc(${xOf(hover)}% + 10px), calc(100% - 160px))`, y: 0, title: h.label, rows: [[valueLabel, `${format(h.value)}${unit}`]] }} />}
      </div>
      <div className={s.xLabels} style={{ marginLeft: 32 }}>
        {points.map(p => <div key={p.label} className={s.xLabel}>{shortLabels ? p.label.split(' ')[0] : p.label}</div>)}
      </div>
    </div>
  )
}
