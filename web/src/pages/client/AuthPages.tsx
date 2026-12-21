import { useState } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router-dom'
import { Alert, Button, Checkbox, Form, Input } from 'antd'
import { api, ApiError } from '../../api/client'
import type { Tokens } from '../../api/types'
import { useAuth } from '../../auth/AuthContext'
import { errorText } from '../../utils/errors'
import { AuthCard, RequireUser, safeNext } from './shared'

export function ClientLoginPage() {
  const { me, ready, login } = useAuth()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const next = safeNext(params.get('next'))
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

  if (ready && me) return <Navigate to={me.role === 'user' ? next : '/panel'} replace />

  const submit = async (values: { email: string; password: string }) => {
    setLoading(true)
    setError(null)
    const email = values.email.trim()
    try {
      const profile = await login(email, values.password)
      navigate(profile.role === 'user' ? next : '/panel', { replace: true })
    } catch (e) {
      if (e instanceof ApiError && e.code === 'email_not_verified') {
        await api('/auth/email/resend', { method: 'POST', auth: false, body: { email } }).catch(() => null)
        navigate(`/verify-email?email=${encodeURIComponent(email)}&next=${encodeURIComponent(next)}`)
        return
      }
      if (e instanceof ApiError && e.code === 'totp_required') {
        navigate('/panel/login')
        return
      }
      setError(errorText(e))
    } finally {
      setLoading(false)
    }
  }

  return (
    <AuthCard title="Вход в Certify" subtitle="Покупайте и продавайте подарочные сертификаты с безопасной сделкой">
      {error && <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />}
      <Form layout="vertical" onFinish={submit} requiredMark={false} size="large">
        <Form.Item name="email" label="E-mail" rules={[{ required: true, message: 'Укажите e-mail' }]}>
          <Input autoComplete="username" placeholder="user1@gmail.com" />
        </Form.Item>
        <Form.Item name="password" label="Пароль" rules={[{ required: true, message: 'Укажите пароль' }]}>
          <Input.Password autoComplete="current-password" />
        </Form.Item>
        <Button type="primary" htmlType="submit" block loading={loading}>
          Войти
        </Button>
      </Form>
      <div style={{ display: 'flex', justifyContent: 'space-between', marginTop: 16 }}>
        <Link to={`/register?next=${encodeURIComponent(next)}`}>Создать аккаунт</Link>
        <Link to="/forgot">Забыли пароль?</Link>
      </div>
    </AuthCard>
  )
}

export function RegisterPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const next = safeNext(params.get('next'))
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

  const submit = async (values: { email: string; password: string; referral?: string; accept: boolean }) => {
    setLoading(true)
    setError(null)
    const email = values.email.trim()
    try {
      await api('/auth/register', {
        method: 'POST',
        auth: false,
        body: { email, password: values.password, accept_terms: values.accept, referral_code: values.referral?.trim().toUpperCase() || undefined },
      })
      navigate(`/verify-email?email=${encodeURIComponent(email)}&next=${encodeURIComponent(next)}`)
    } catch (e) {
      setError(errorText(e))
    } finally {
      setLoading(false)
    }
  }

  return (
    <AuthCard title="Регистрация" subtitle="Пароль — не короче 8 символов, с буквами и цифрами">
      {error && <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />}
      <Form layout="vertical" onFinish={submit} requiredMark={false} size="large" initialValues={{ referral: params.get('ref') ?? '' }}>
        <Form.Item name="email" label="E-mail" rules={[{ required: true, message: 'Укажите e-mail' }]}>
          <Input autoComplete="email" />
        </Form.Item>
        <Form.Item name="password" label="Пароль" rules={[{ required: true, message: 'Придумайте пароль' }]}>
          <Input.Password autoComplete="new-password" />
        </Form.Item>
        <Form.Item name="referral" label="Код приглашения (необязательно)">
          <Input placeholder="ANA7K2" />
        </Form.Item>
        <Form.Item
          name="accept"
          valuePropName="checked"
          rules={[{ validator: (_, v) => (v ? Promise.resolve() : Promise.reject(new Error('Нужно согласие'))) }]}
        >
          <Checkbox>Принимаю условия сервиса и политику обработки персональных данных</Checkbox>
        </Form.Item>
        <Button type="primary" htmlType="submit" block loading={loading}>
          Получить код на e-mail
        </Button>
      </Form>
      <div style={{ marginTop: 16 }}>
        Уже есть аккаунт? <Link to={`/login?next=${encodeURIComponent(next)}`}>Войти</Link>
      </div>
    </AuthCard>
  )
}

export function VerifyEmailPage() {
  const { acceptTokens } = useAuth()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const email = params.get('email') ?? ''
  const next = safeNext(params.get('next'))
  const [error, setError] = useState<string | null>(null)
  const [info, setInfo] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

  const submit = async (values: { code: string }) => {
    setLoading(true)
    setError(null)
    try {
      const tokens = await api<Tokens>('/auth/email/verify', {
        method: 'POST',
        auth: false,
        body: { email, code: values.code.trim(), device_name: 'Сайт Certify' },
      })
      await acceptTokens(tokens)
      navigate(next, { replace: true })
    } catch (e) {
      setError(errorText(e))
    } finally {
      setLoading(false)
    }
  }

  return (
    <AuthCard
      title="Подтверждение e-mail"
      subtitle={
        <>
          Мы отправили 6-значный код на <b>{email}</b>. На тестовом стенде письма приходят в{' '}
          <a href="http://localhost:8025" target="_blank" rel="noreferrer">
            Mailpit
          </a>
          .
        </>
      }
    >
      {error && <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />}
      {info && <Alert type="success" showIcon message={info} style={{ marginBottom: 16 }} />}
      <Form layout="vertical" onFinish={submit} requiredMark={false} size="large">
        <Form.Item name="code" label="Код из письма" rules={[{ required: true, len: 6, message: 'Введите 6 цифр' }]}>
          <Input inputMode="numeric" maxLength={6} autoFocus />
        </Form.Item>
        <Button type="primary" htmlType="submit" block loading={loading}>
          Подтвердить
        </Button>
      </Form>
      <Button
        type="link"
        style={{ marginTop: 12, padding: 0 }}
        onClick={async () => {
          try {
            await api('/auth/email/resend', { method: 'POST', auth: false, body: { email } })
            setInfo('Новый код отправлен')
          } catch (e) {
            setError(errorText(e))
          }
        }}
      >
        Отправить код ещё раз
      </Button>
    </AuthCard>
  )
}

export function ForgotPage() {
  const [email, setEmail] = useState('')
  const [sent, setSent] = useState(false)
  const [done, setDone] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

  const submit = async (values: { email: string; code?: string; password?: string }) => {
    setLoading(true)
    setError(null)
    try {
      if (!sent) {
        await api('/auth/password/forgot', { method: 'POST', auth: false, body: { email: values.email.trim() } })
        setEmail(values.email.trim())
        setSent(true)
      } else {
        await api('/auth/password/reset', { method: 'POST', auth: false, body: { email, code: values.code, new_password: values.password } })
        setDone(true)
      }
    } catch (e) {
      setError(errorText(e))
    } finally {
      setLoading(false)
    }
  }

  return (
    <AuthCard title="Восстановление пароля" subtitle="После смены пароля все сеансы будут завершены">
      {error && <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />}
      {done ? (
        <>
          <Alert type="success" showIcon message="Пароль изменён" style={{ marginBottom: 16 }} />
          <Link to="/login" className="btn btn-primary" style={{ width: '100%' }}>
            Войти
          </Link>
        </>
      ) : (
        <Form layout="vertical" onFinish={submit} requiredMark={false} size="large">
          <Form.Item name="email" label="E-mail" rules={[{ required: true, message: 'Укажите e-mail' }]}>
            <Input disabled={sent} />
          </Form.Item>
          {sent && (
            <>
              <Form.Item name="code" label="Код из письма" rules={[{ required: true, message: 'Введите код' }]}>
                <Input inputMode="numeric" maxLength={6} />
              </Form.Item>
              <Form.Item name="password" label="Новый пароль" rules={[{ required: true, message: 'Придумайте пароль' }]}>
                <Input.Password autoComplete="new-password" />
              </Form.Item>
            </>
          )}
          <Button type="primary" htmlType="submit" block loading={loading}>
            {sent ? 'Сменить пароль' : 'Получить код'}
          </Button>
        </Form>
      )}
    </AuthCard>
  )
}

function PhoneForm() {
  const { acceptTokens } = useAuth()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const next = safeNext(params.get('next'))
  const [phone, setPhone] = useState('')
  const [sent, setSent] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

  const submit = async (values: { phone: string; code?: string }) => {
    setLoading(true)
    setError(null)
    try {
      if (!sent) {
        const normalized = '+' + values.phone.replace(/\D/g, '')
        await api('/auth/phone/send-code', { method: 'POST', body: { phone: normalized } })
        setPhone(normalized)
        setSent(true)
      } else {
        const tokens = await api<Tokens>('/auth/phone/verify', { method: 'POST', body: { phone, code: values.code } })
        await acceptTokens(tokens)
        navigate(next, { replace: true })
      }
    } catch (e) {
      setError(errorText(e))
    } finally {
      setLoading(false)
    }
  }

  return (
    <AuthCard
      title="Подтверждение телефона"
      subtitle={
        <>
          Покупать и продавать можно только с подтверждённым номером. SMS на тестовом стенде приходят в{' '}
          <a href="http://localhost:8025" target="_blank" rel="noreferrer">
            Mailpit
          </a>
          .
        </>
      }
    >
      {error && <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />}
      <Form layout="vertical" onFinish={submit} requiredMark={false} size="large" initialValues={{ phone: '+7' }}>
        <Form.Item name="phone" label="Номер телефона" rules={[{ required: true, message: 'Укажите номер' }]}>
          <Input inputMode="tel" disabled={sent} />
        </Form.Item>
        {sent && (
          <Form.Item name="code" label="Код из SMS" rules={[{ required: true, message: 'Введите код' }]}>
            <Input inputMode="numeric" maxLength={6} autoFocus />
          </Form.Item>
        )}
        <Button type="primary" htmlType="submit" block loading={loading}>
          {sent ? 'Подтвердить' : 'Получить код'}
        </Button>
      </Form>
      {sent && (
        <Button type="link" style={{ marginTop: 12, padding: 0 }} onClick={() => setSent(false)}>
          Изменить номер
        </Button>
      )}
    </AuthCard>
  )
}

export function PhonePage() {
  return (
    <RequireUser>
      <PhoneForm />
    </RequireUser>
  )
}
