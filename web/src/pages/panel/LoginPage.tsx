import { useState } from 'react'
import { Navigate, useNavigate } from 'react-router-dom'
import { Alert, Button, Form, Input } from 'antd'
import { ApiError } from '../../api/client'
import { useAuth } from '../../auth/AuthContext'
import { BrandMark } from '../../components/ui'

export default function LoginPage() {
  const { me, login, logout, ready } = useAuth()
  const navigate = useNavigate()
  const [error, setError] = useState<string | null>(null)
  const [needTotp, setNeedTotp] = useState(false)
  const [loading, setLoading] = useState(false)

  if (ready && me && me.role !== 'user') return <Navigate to="/panel" replace />

  const submit = async (values: { email: string; password: string; totp?: string }) => {
    setLoading(true)
    setError(null)
    try {
      const profile = await login(values.email.trim(), values.password, values.totp)
      if (profile.role === 'user') {
        await logout()
        setError('Панель доступна только модераторам и администраторам')
        return
      }
      navigate('/panel', { replace: true })
    } catch (e) {
      if (e instanceof ApiError && (e.code === 'totp_required' || e.code === 'invalid_totp')) {
        setNeedTotp(true)
        setError(e.code === 'invalid_totp' ? e.message : null)
      } else {
        setError(e instanceof ApiError ? e.message : 'Не удалось войти')
      }
    } finally {
      setLoading(false)
    }
  }

  return (
    <div style={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 24 }}>
      <div className="card" style={{ width: 420, padding: 32 }}>
        <div className="brand" style={{ marginBottom: 24 }}>
          <BrandMark />
          Certify
          <span className="badge tone-primary" style={{ marginLeft: 4 }}>
            Панель
          </span>
        </div>
        <h1 className="h-screen" style={{ marginBottom: 4 }}>
          Вход для сотрудников
        </h1>
        <p className="secondary" style={{ marginTop: 0, marginBottom: 24 }}>
          Модераторы и администраторы. Сессия завершится после 30 минут бездействия.
        </p>
        {error && <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />}
        <Form layout="vertical" onFinish={submit} requiredMark={false} size="large">
          <Form.Item name="email" label="E-mail" rules={[{ required: true, message: 'Укажите e-mail' }]}>
            <Input autoComplete="username" placeholder="moder@gmail.com" />
          </Form.Item>
          <Form.Item name="password" label="Пароль" rules={[{ required: true, message: 'Укажите пароль' }]}>
            <Input.Password autoComplete="current-password" />
          </Form.Item>
          {needTotp && (
            <Form.Item name="totp" label="Код из приложения-аутентификатора" rules={[{ required: true, message: 'Введите 6 цифр' }]}>
              <Input inputMode="numeric" maxLength={6} autoFocus />
            </Form.Item>
          )}
          <Button type="primary" htmlType="submit" block loading={loading}>
            Войти
          </Button>
        </Form>
      </div>
    </div>
  )
}
