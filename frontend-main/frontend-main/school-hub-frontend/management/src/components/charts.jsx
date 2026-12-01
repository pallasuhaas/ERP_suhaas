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
export function GroupedBars({ data, series, height = 200, format = inrAxis, formatTip = inr }) {
  const [tip, setTip] = useState(null)
  if (!data?.length) return <div className={`${s.root} ${s.empty}`}>No data for this period.</div>
  const { top: max, ticks: tickValues } = niceTicks(Math.max(...data.flatMap(d => series.map(x => d.values[x.key] || 0))))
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

/** Part-to-whole as one segmented bar (<= 6 parts). parts: [{label, value, color}] */
export function SegmentBar({ parts }) {
  const total = parts.reduce((a, p) => a + p.value, 0)
  if (!total) return <div className={`${s.root} ${s.empty}`}>No payments recorded yet.</div>
  return (
    <div className={s.root}>
      <div className={s.seg} role="img" aria-label={parts.map(p => `${p.label} ${p.value}`).join(', ')}>
        {parts.filter(p => p.value > 0).map(p => {
          const share = (p.value / total) * 100
          return (
            <div key={p.label} className={s.segPart} style={{ flex: p.value, background: p.color }}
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
