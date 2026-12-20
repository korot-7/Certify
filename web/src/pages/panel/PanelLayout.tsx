import { useMemo } from 'react'
import { Link, Navigate, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { Button, Layout, Menu, Spin } from 'antd'
import {
  AuditOutlined,
  BarChartOutlined,
  CheckCircleOutlined,
  DashboardOutlined,
  LogoutOutlined,
  MessageOutlined,
  SettingOutlined,
  ShopOutlined,
  SolutionOutlined,
  TeamOutlined,
  WarningOutlined,
} from '@ant-design/icons'
import { useAuth } from '../../auth/AuthContext'
import { BrandMark } from '../../components/ui'
import { ROLE_LABELS } from '../../utils/format'

const { Sider, Header, Content } = Layout

export default function PanelLayout() {
  const { me, ready, logout } = useAuth()
  const location = useLocation()
  const navigate = useNavigate()

  const items = useMemo(() => {
    if (!me) return []
    const common = [{ key: '/panel', icon: <DashboardOutlined />, label: <Link to="/panel">Обзор</Link> }]
    if (me.role === 'moderator') {
      return [
        ...common,
        { key: '/panel/queue', icon: <CheckCircleOutlined />, label: <Link to="/panel/queue">Очередь проверки</Link> },
        { key: '/panel/disputes', icon: <WarningOutlined />, label: <Link to="/panel/disputes">Споры</Link> },
        { key: '/panel/users', icon: <TeamOutlined />, label: <Link to="/panel/users">Пользователи</Link> },
        { key: '/panel/reviews', icon: <MessageOutlined />, label: <Link to="/panel/reviews">Отзывы</Link> },
        { key: '/panel/audit', icon: <AuditOutlined />, label: <Link to="/panel/audit">Мой журнал</Link> },
      ]
    }
    return [
      ...common,
      { key: '/panel/reports', icon: <BarChartOutlined />, label: <Link to="/panel/reports">Отчёты</Link> },
      { key: '/panel/stores', icon: <ShopOutlined />, label: <Link to="/panel/stores">Магазины</Link> },
      { key: '/panel/settings', icon: <SettingOutlined />, label: <Link to="/panel/settings">Правила сервиса</Link> },
      { key: '/panel/staff', icon: <SolutionOutlined />, label: <Link to="/panel/staff">Сотрудники</Link> },
      { key: '/panel/users', icon: <TeamOutlined />, label: <Link to="/panel/users">Пользователи</Link> },
      { key: '/panel/audit', icon: <AuditOutlined />, label: <Link to="/panel/audit">Журнал аудита</Link> },
    ]
  }, [me])

  if (!ready) {
    return (
      <div style={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
        <Spin size="large" />
      </div>
    )
  }
  if (!me || me.role === 'user') return <Navigate to="/panel/login" replace />

  const selected =
    items
      .map((i) => i.key)
      .filter((k) => location.pathname === k || (k !== '/panel' && location.pathname.startsWith(k)))
      .sort((a, b) => b.length - a.length)[0] ?? '/panel'

  return (
    <Layout className="panel-layout" style={{ minHeight: '100vh' }}>
      <Sider width={248} theme="dark">
        <div className="panel-brand">
          <BrandMark />
          Certify
        </div>
        <Menu theme="dark" mode="inline" selectedKeys={[selected]} items={items} style={{ padding: '0 8px' }} />
      </Sider>
      <Layout>
        <Header style={{ display: 'flex', alignItems: 'center', justifyContent: 'flex-end', gap: 16, borderBottom: '1px solid var(--line)', padding: '0 24px' }}>
          <div style={{ textAlign: 'right', lineHeight: '18px' }}>
            <div style={{ fontWeight: 600 }}>{me.display_name}</div>
            <div className="muted" style={{ fontSize: 12 }}>
              {ROLE_LABELS[me.role]} · {me.email}
            </div>
          </div>
          <Button
            icon={<LogoutOutlined />}
            onClick={async () => {
              await logout()
              navigate('/panel/login', { replace: true })
            }}
          >
            Выйти
          </Button>
        </Header>
        <Content style={{ padding: 24 }}>
          <Outlet />
        </Content>
      </Layout>
    </Layout>
  )
}
