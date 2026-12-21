import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom'
import { Badge as AntBadge, Dropdown } from 'antd'
import { BellOutlined } from '@ant-design/icons'
import { useAuth } from '../../auth/AuthContext'
import { Avatar, BrandMark } from '../../components/ui'

export default function PublicLayout() {
  const { me, ready, logout } = useAuth()
  const navigate = useNavigate()
  const client = me !== null && me.role === 'user'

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
            {client && <NavLink to="/deals">Мои сделки</NavLink>}
            <NavLink to="/how-it-works">Как работает безопасная сделка</NavLink>
          </nav>
          {ready && (
            <div className="header-actions">
              {(client || !me) && (
                <Link to="/sell" className="btn btn-primary btn-header">
                  Продать
                </Link>
              )}
              {client && (
                <Link to="/notifications" className="icon-link" aria-label="Уведомления">
                  <AntBadge count={me.unread_notifications ?? 0} size="small">
                    <BellOutlined style={{ fontSize: 22 }} />
                  </AntBadge>
                </Link>
              )}
              {client && (
                <Dropdown
                  trigger={['click']}
                  menu={{
                    items: [
                      { key: 'profile', label: 'Профиль и выплаты', onClick: () => navigate('/profile') },
                      { key: 'deals', label: 'Мои сделки', onClick: () => navigate('/deals') },
                      { key: 'listings', label: 'Мои объявления', onClick: () => navigate('/deals?tab=listings') },
                      { type: 'divider' },
                      {
                        key: 'logout',
                        label: 'Выйти',
                        danger: true,
                        onClick: async () => {
                          await logout()
                          navigate('/')
                        },
                      },
                    ],
                  }}
                >
                  <button type="button" className="user-button">
                    <Avatar name={me.display_name} size={36} />
                    <span className="user-name">{me.display_name}</span>
                  </button>
                </Dropdown>
              )}
              {me && !client && (
                <Link to="/panel" className="btn btn-small">
                  Панель
                </Link>
              )}
              {!me && (
                <Link to="/login" className="btn btn-small">
                  Войти
                </Link>
              )}
            </div>
          )}
        </div>
      </header>
      <main className="site-main" style={{ paddingTop: 24, paddingBottom: 48 }}>
        <Outlet />
      </main>
      <footer style={{ borderTop: '1px solid var(--line)', padding: '24px 0', background: '#fff' }}>
        <div className="site-main secondary" style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 12 }}>
          <span>© Certify, 2026 · Новосибирск</span>
          <span>
            Сайт и приложения для iOS и Android · <Link to="/panel/login">Вход для сотрудников</Link>
          </span>
        </div>
      </footer>
    </>
  )
}
