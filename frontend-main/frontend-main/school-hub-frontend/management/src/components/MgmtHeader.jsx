import styles from './MgmtHeader.module.css'

export default function MgmtHeader({ title, onMenu, onNavigate, connected = false }) {
  return (
    <header className={styles.header}>
      <button className={styles.menuBtn} onClick={onMenu} aria-label="Open menu" aria-controls="main-menu">☰</button>
      <div>
        <h1 className={styles.title}>{title}</h1>
        <div className={styles.breadcrumb}>SchoolHub ERP · Management</div>
      </div>
      <div className={styles.right}>
        {/* BUG-024: only claim live data on pages that actually load it */}
        {connected
          ? <div className={styles.dataTag} title="This page loads live figures from the backend">● Live data</div>
          : <div className={styles.dataTag} title="This page is not wired to the backend yet">🔌 Data not connected yet</div>}
        <button className={styles.notifBtn}>🔔<span className={styles.dot} /></button>
        <button className={styles.avatar} onClick={() => onNavigate('settings')}>MG</button>
      </div>
    </header>
  )
}
