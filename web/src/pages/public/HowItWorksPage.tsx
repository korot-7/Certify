import { Link, useParams } from 'react-router-dom'
import { Alert } from 'antd'
import { SafeDealSteps, ShieldIcon } from '../../components/ui'

const FAQ = [
  ['Что если код не сработает?', 'Откройте спор в течение 72 часов. Мы повторно запросим магазин и при подтверждении вернём деньги на карту.'],
  ['Когда продавец получает деньги?', 'Только после того, как покупатель подтвердил, что код сработал, или через 72 часа без претензий.'],
  ['Сколько стоит продажа?', 'Комиссия 10% удерживается из суммы продажи только при успешной сделке. Для приглашённых друзей — скидка.'],
  ['Как проверяются сертификаты?', 'Через API магазина, если интеграция есть, или вручную модератором. Повторно продать один и тот же код нельзя.'],
]

export default function HowItWorksPage() {
  const { code } = useParams()
  return (
    <div style={{ maxWidth: 880, display: 'grid', gap: 16 }}>
      {code && (
        <Alert
          type="success"
          showIcon
          message={`Вас пригласили в Certify. Код приглашения: ${code.toUpperCase()}`}
          description={
            <>
              Укажите его при регистрации — пригласивший получит сниженную комиссию на продажи.{' '}
              <Link to={`/register?ref=${code.toUpperCase()}`}>Зарегистрироваться</Link>
            </>
          }
        />
      )}
      <div className="card" style={{ padding: 32 }}>
        <div style={{ display: 'flex', gap: 12, alignItems: 'center', color: 'var(--trust)' }}>
          <ShieldIcon size={28} />
          <span className="caption" style={{ color: 'var(--trust)' }}>
            Безопасная сделка
          </span>
        </div>
        <h1 className="display" style={{ margin: '12px 0 8px' }}>
          Деньги продавцу — только когда код сработал
        </h1>
        <p className="secondary" style={{ margin: '0 0 24px', maxWidth: 620 }}>
          Certify удерживает оплату у платёжного провайдера, пока покупатель не убедится, что сертификат действует. Коды хранятся в зашифрованном виде и
          показываются только покупателю после оплаты.
        </p>
        <SafeDealSteps />
      </div>
      <div className="card">
        <div className="subtitle" style={{ marginBottom: 12 }}>
          Частые вопросы
        </div>
        {FAQ.map(([q, a]) => (
          <div key={q} style={{ padding: '12px 0', borderTop: '1px solid var(--line)' }}>
            <div style={{ fontWeight: 600 }}>{q}</div>
            <div className="secondary">{a}</div>
          </div>
        ))}
      </div>
    </div>
  )
}
