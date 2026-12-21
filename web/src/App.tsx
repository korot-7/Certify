import { Navigate, Route, Routes } from 'react-router-dom'
import PublicLayout from './pages/public/PublicLayout'
import CatalogPage from './pages/public/CatalogPage'
import ListingPage from './pages/public/ListingPage'
import HowItWorksPage from './pages/public/HowItWorksPage'
import SellerPage from './pages/public/SellerPage'
import LoginPage from './pages/panel/LoginPage'
import PanelLayout from './pages/panel/PanelLayout'
import QueuePage from './pages/panel/QueuePage'
import DisputesPage from './pages/panel/DisputesPage'
import DisputeDetailPage from './pages/panel/DisputeDetailPage'
import UsersPage from './pages/panel/UsersPage'
import UserCardPage from './pages/panel/UserCardPage'
import ReviewsPage from './pages/panel/ReviewsPage'
import StoresPage from './pages/panel/StoresPage'
import SettingsPage from './pages/panel/SettingsPage'
import StaffPage from './pages/panel/StaffPage'
import ReportsPage from './pages/panel/ReportsPage'
import AuditPage from './pages/panel/AuditPage'
import PanelHome from './pages/panel/PanelHome'
import { ClientLoginPage, ForgotPage, PhonePage, RegisterPage, VerifyEmailPage } from './pages/client/AuthPages'
import { DealPage, DealsPage, DisputePage, OpenDisputePage, PaymentReturnPage } from './pages/client/DealPages'
import { NotificationsPage, ProfilePage } from './pages/client/AccountPages'
import SellPage from './pages/client/SellPage'

export default function App() {
  return (
    <Routes>
      <Route element={<PublicLayout />}>
        <Route index element={<CatalogPage />} />
        <Route path="listings/:id" element={<ListingPage />} />
        <Route path="users/:id" element={<SellerPage />} />
        <Route path="how-it-works" element={<HowItWorksPage />} />
        <Route path="r/:code" element={<HowItWorksPage />} />
        <Route path="login" element={<ClientLoginPage />} />
        <Route path="register" element={<RegisterPage />} />
        <Route path="verify-email" element={<VerifyEmailPage />} />
        <Route path="forgot" element={<ForgotPage />} />
        <Route path="phone" element={<PhonePage />} />
        <Route path="sell" element={<SellPage />} />
        <Route path="deals" element={<DealsPage />} />
        <Route path="deals/:id" element={<DealPage />} />
        <Route path="deals/:id/dispute" element={<OpenDisputePage />} />
        <Route path="disputes/:id" element={<DisputePage />} />
        <Route path="notifications" element={<NotificationsPage />} />
        <Route path="profile" element={<ProfilePage />} />
        <Route path="payment-return" element={<PaymentReturnPage />} />
      </Route>
      <Route path="panel/login" element={<LoginPage />} />
      <Route path="panel" element={<PanelLayout />}>
        <Route index element={<PanelHome />} />
        <Route path="queue" element={<QueuePage />} />
        <Route path="disputes" element={<DisputesPage />} />
        <Route path="disputes/:id" element={<DisputeDetailPage />} />
        <Route path="users" element={<UsersPage />} />
        <Route path="users/:id" element={<UserCardPage />} />
        <Route path="reviews" element={<ReviewsPage />} />
        <Route path="stores" element={<StoresPage />} />
        <Route path="settings" element={<SettingsPage />} />
        <Route path="staff" element={<StaffPage />} />
        <Route path="reports" element={<ReportsPage />} />
        <Route path="audit" element={<AuditPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
