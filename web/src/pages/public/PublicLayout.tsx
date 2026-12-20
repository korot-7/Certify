import { Link, NavLink, Outlet } from 'react-router-dom'
import { BrandMark } from '../../components/ui'

export default function PublicLayout() {
  return (
    <>
      <header className="site-header">
        <div className="site-header-inner">
          <Link to="/" className="brand">
            <BrandMark />
            Certify
          </Link>
          <nav className="site-nav">
            <NavLink to="/" end>
              Каталог
            </NavLink>
            <NavLink to="/how-it-works">Как работает безопасная сделка</NavLink>
          </nav>
          <Link to="/panel" className="btn btn-small">
            Вход для сотрудников
          </Link>
        </div>
      </header>
      <main className="site-main" style={{ paddingTop: 24, paddingBottom: 48 }}>
        <Outlet />
      </main>
      <footer style={{ borderTop: '1px solid var(--line)', padding: '24px 0', background: '#fff' }}>
        <div className="site-main secondary" style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 12 }}>
          <span>© Certify, 2026 · Новосибирск</span>
          <span>Покупка и продажа — в мобильном приложении Certify для iOS и Android</span>
        </div>
      </footer>
    </>
  )
}
