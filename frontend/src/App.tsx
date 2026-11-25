import { lazy, Suspense, useEffect, useState } from 'react'
import type { ReactNode } from 'react'
import { Avatar, Badge, Button, Dropdown, Spin } from 'antd'
import { ShoppingCartOutlined } from '@ant-design/icons'
import { AuthProvider, useAuth } from './context/AuthContext'
import { CartProvider, useCart } from './context/CartContext'
import { Icon } from './components/ui'
import { Link, Redirect, navigate, useRoute } from './components/navigation'
import { orderDetailId } from './services/orderNavigation'
import AuthPage from './pages/AuthPage'
import type { AuthView } from './pages/AuthPage'
import AccountPage from './pages/AccountPage'
import ChatWidget from './components/ChatWidget'

const CustomersPage = lazy(() => import('./pages/CustomersPage'))
const AdminProductsPage = lazy(() => import('./pages/AdminProductsPage'))
const AdminCategoriesPage = lazy(() => import('./pages/AdminCategoriesPage'))
const AdminOrdersPage = lazy(() => import('./pages/AdminOrdersPage'))
const AdminKnowledgePage = lazy(() => import('./pages/AdminKnowledgePage'))
const OrdersPage = lazy(() => import('./pages/OrdersPage'))
const OrderDetailPage = lazy(() => import('./pages/OrderDetailPage'))
const MenuPage = lazy(() => import('./pages/MenuPage'))
const CartPage = lazy(() => import('./pages/CartPage'))
const ProductDetailPage = lazy(() => import('./pages/ProductDetailPage'))

function Brand() {
  return (
    <Link className="brand" href="/" aria-label="3T Coffee - Trang chủ">
      <span className="brand-symbol">
        <img src="/images/logo.png" alt="Logo 3T Coffee" width={84} height={56} />
      </span>
      <span className="sr-only">3T Coffee</span>
    </Link>
  )
}

function LandingPage({ dialogOpen = false }: { dialogOpen?: boolean }) {
  return (
    <main id="main-content" className="landing-page">
      <section className="landing-hero" aria-labelledby={dialogOpen ? 'home-title' : 'page-title'}>
        <p className="hero-brand">3T Coffee</p>
        <h1 id={dialogOpen ? 'home-title' : 'page-title'} tabIndex={-1}>
          Một tách cà phê.<br />Một khoảng bình yên.
        </h1>
        <p className="hero-description">Chào bạn đến với 3T Coffee.</p>
        <Link className="hero-cta" href="/menu">Khám phá thực đơn</Link>
      </section>
      <section id="coffee-menu" className="coffee-intro" aria-labelledby="menu-title">
        <div>
          <h2 id="menu-title">Cà phê cho mỗi ngày</h2>
          <p>Từ vị cà phê đậm đà đến một ly sữa dịu nhẹ, luôn có một hương vị dành cho bạn.</p>
        </div>
        <div className="menu-intro-note">
          <Icon name="cup" size={28} />
          <p>
            Thực đơn phong phú với nhiều món ngon.<br />
            <Link href="/menu" style={{ color: 'inherit', textDecoration: 'underline', fontWeight: 600 }}>
              Xem thực đơn chi tiết tại đây →
            </Link>
          </p>
        </div>
      </section>
    </main>
  )
}

function AccountLayout({
  path,
  children,
}: {
  path: string
  children: ReactNode
}) {
  const { session } = useAuth()
  const isAdmin = session?.user.roles.includes('ADMIN')
  const isAdminArea = path === '/admin' || path.startsWith('/admin/')

  return (
    <main id="main-content" className="account-layout">
      <aside className="account-sidebar">

        <nav aria-label={isAdminArea ? 'Quản trị' : 'Tài khoản'} className="account-nav">
          {!isAdminArea && <>
          <Link
            href="/account"
            className={path === '/account' ? 'active' : ''}
            aria-current={path === '/account' ? 'page' : undefined}
          >
            <Icon name="user" />Thông tin cá nhân
          </Link>



          {session?.user.passwordLoginEnabled !== false && (
            <Link
              href="/account/password"
              className={path === '/account/password' ? 'active' : ''}
              aria-current={path === '/account/password' ? 'page' : undefined}
            >
              <Icon name="lock" />Đổi mật khẩu
            </Link>
          )}

          </>}

          {isAdmin && isAdminArea && (
            <>
              <Link
                href="/admin/orders"
                className={path === '/admin' || path === '/admin/orders' ? 'active' : ''}
                aria-current={path === '/admin' || path === '/admin/orders' ? 'page' : undefined}
              >
                <Icon name="cup" />Quản lý đơn hàng
              </Link>
              <Link
                href="/admin/products"
                className={path === '/admin/products' ? 'active' : ''}
                aria-current={path === '/admin/products' ? 'page' : undefined}
              >
                <Icon name="cup" />Quản lý sản phẩm
              </Link>
              <Link
                href="/admin/categories"
                className={path === '/admin/categories' ? 'active' : ''}
                aria-current={path === '/admin/categories' ? 'page' : undefined}
              >
                <Icon name="shield" />Quản lý danh mục
              </Link>
              <Link
                href="/admin/customers"
                className={path === '/admin/customers' ? 'active' : ''}
                aria-current={path === '/admin/customers' ? 'page' : undefined}
              >
                <Icon name="users" />Tài khoản khách hàng
              </Link>
              <Link
                href="/admin/knowledge"
                className={path === '/admin/knowledge' ? 'active' : ''}
                aria-current={path === '/admin/knowledge' ? 'page' : undefined}
              >
                <Icon name="leaf" />Tài liệu tri thức
              </Link>
            </>
          )}
        </nav>

      </aside>

      <div className="account-content">{children}</div>
    </main>
  )
}

function Application() {
  const route = useRoute()
  const path = route.split('?')[0].replace(/\/$/, '') || '/'
  const detailOrderId = orderDetailId(path)
  const { session, logout, getGeneration } = useAuth()
  const { items, isCartOpen, setIsCartOpen } = useCart()
  const productCount = new Set(items.map(item => item.productId)).size
  const [loggingOut, setLoggingOut] = useState(false)
  const isPrivate = path.startsWith('/account') || path.startsWith('/admin') || path === '/oder' || detailOrderId !== null
  const view = path.slice(1)
  const isAuth = ['login', 'register', 'forgot-password', 'reset-password'].includes(view)

  useEffect(() => {
    if (isCartOpen) {
      setIsCartOpen(false)
      navigate('/cart')
    }
  }, [isCartOpen, setIsCartOpen])

  useEffect(() => {
    const titles: Record<string, string> = {
      '/admin': 'Trang quản trị',
      '/': 'Trang chủ',
      '/menu': 'Thực đơn',
      '/cart': 'Giỏ hàng',
      '/login': 'Đăng nhập',
      '/register': 'Đăng ký',
      '/forgot-password': 'Quên mật khẩu',
      '/reset-password': 'Đặt lại mật khẩu',
      '/account': 'Thông tin cá nhân',
      '/oder': 'Đơn hàng của tôi',
      '/account/password': 'Đổi mật khẩu',
      '/admin/orders': 'Quản lý đơn hàng',
      '/admin/products': 'Quản lý sản phẩm',
      '/admin/categories': 'Quản lý danh mục',
      '/admin/knowledge': 'Tài liệu tri thức RAG',
      '/admin/customers': 'Tài khoản khách hàng',
    }
    document.title = `${(detailOrderId !== null ? 'Chi tiết đơn hàng' : /^\/products\/[1-9]\d*$/.test(path) ? 'Chi tiết sản phẩm' : titles[path]) ?? 'Không tìm thấy trang'} | 3T Coffee`
    document.getElementById('page-title')?.focus({ preventScroll: true })
  }, [path])

  async function signOut() {
    if (loggingOut) return
    setLoggingOut(true)
    const expectedGeneration = getGeneration() + 1
    const revoked = await logout()
    if (getGeneration() === expectedGeneration) navigate(`/login?logout=${revoked ? '1' : 'local'}`, true)
    setLoggingOut(false)
  }

  let page: ReactNode
  if (isPrivate && !session) {
    page = <Redirect to={`/login?next=${encodeURIComponent(path)}`} />
  } else if (session && isAuth && view !== 'reset-password') {
    page = <Redirect to="/account" />
  } else if (isAuth) {
    page = <><LandingPage dialogOpen /><AuthPage key={route} view={view as AuthView} /></>
  } else if (path === '/') {
    page = <LandingPage />
  } else if (path === '/menu') {
    page = <MenuPage />
  } else if (path === '/cart') {
    page = <CartPage />
  } else if (/^\/products\/[1-9]\d*$/.test(path) && Number.isSafeInteger(Number(path.split('/')[2]))) {
    page = <ProductDetailPage key={path} id={Number(path.split('/')[2])}/>
  } else if (path === '/account/orders' || /^\/account\/orders\/[1-9]\d*$/.test(path)) {
    page = <Redirect to={path.replace('/account/orders', '/oder')} />
  } else if (path === '/oder' || detailOrderId !== null) {
    page = <main id="main-content" className="order-page-container">
      {detailOrderId !== null
        ? <OrderDetailPage key={`${session?.user.id}-${getGeneration()}-${detailOrderId}`} orderId={detailOrderId}/>
        : <OrdersPage key={`${session?.user.id}-${getGeneration()}`} />}
    </main>
  } else if (
    path === '/account' ||
    path === '/account/password' ||
    path === '/admin' ||
    path === '/admin/orders' ||
    path === '/admin/customers' ||
    path === '/admin/products' ||
    path === '/admin/categories' ||
    path === '/admin/knowledge'
  ) {
    page = (
      <AccountLayout path={path}>
        {path.startsWith('/admin') ? (
          session?.user.roles.includes('ADMIN') ? (
            path === '/admin' || path === '/admin/orders' ? <AdminOrdersPage />
            : path === '/admin/products' ? <AdminProductsPage />
            : path === '/admin/categories' ? <AdminCategoriesPage />
            : path === '/admin/knowledge' ? <AdminKnowledgePage key={`${session?.user.id}-${getGeneration()}`} />
            : <CustomersPage />
          ) : (
            <div className="content-card forbidden">
              <Icon name="shield" size={40} />
              <h1 id="page-title" tabIndex={-1}>Bạn chưa có quyền truy cập</h1>
              <p>Trang này dành cho quản trị viên.</p>
              <Button type="primary" href="/account">Về tài khoản của tôi</Button>
            </div>
          )
        ) : (
          <AccountPage key={path} password={path.endsWith('/password')} />
        )}
      </AccountLayout>
    )
  } else {
    page = (
      <main id="main-content" className="empty-state not-found">
        <Icon name="cup" size={48} />
        <h1 id="page-title" tabIndex={-1}>Chưa tìm thấy góc này.</h1>
        <p>Trang bạn đang tìm không tồn tại hoặc đã được chuyển đi.</p>
        <Button type="primary" href={session ? '/account' : '/login'}>
          Quay về trang tài khoản
        </Button>
      </main>
    )
  }

  return (
    <div className="app-shell">
      <a className="skip-link" href="#main-content">Đến nội dung chính</a>
      <header className="site-header">
        <div className="header-inner">
          <div className="header-left">
            <Brand />
            <nav className="primary-nav" aria-label="Điều hướng chính">
              <Link href="/" className={path === '/' ? 'active' : ''}>Trang chủ</Link>
              <Link href="/menu" className={path === '/menu' || path.startsWith('/products/') ? 'active' : ''}>Thực đơn</Link>
            </nav>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 16 }}>
            <Button
              type="text"
              onClick={() => navigate('/cart')}
              style={{ display: 'flex', alignItems: 'center', gap: 6, padding: '4px 10px' }}
            >
              <Badge count={productCount} size="small" offset={[2, -2]} style={{ backgroundColor: '#b3261e' }}>
                <ShoppingCartOutlined style={{ fontSize: 20, color: '#333' }} />
              </Badge>
              <span style={{ fontSize: 14, fontWeight: 500 }}>Giỏ hàng</span>
            </Button>

            <nav className="header-nav" aria-label="Tài khoản">
              {session ? (
                <Dropdown
                  trigger={['hover', 'click']}
                  placement="bottomRight"
                  menu={{
                    className: 'account-dropdown-menu',
                    items: [
                      ...(session.user.roles.includes('ADMIN')
                        ? [{ key: 'admin', icon: <Icon name="shield" size={18} />, label: <Link href="/admin">Trang quản trị</Link> }]
                        : []),
                      { key: 'orders', icon: <Icon name="cup" size={18} />, label: <Link href="/oder">Đơn hàng của tôi</Link> },
                      { key: 'profile', icon: <Icon name="user" size={18} />, label: <Link href="/account">Hồ sơ cá nhân</Link> },
                      ...(session.user.passwordLoginEnabled !== false
                        ? [{ key: 'password', icon: <Icon name="lock" size={18} />, label: <Link href="/account/password">Đổi mật khẩu</Link> }]
                        : []),
                      { type: 'divider' as const },
                      { key: 'logout', icon: <Icon name="logout" size={18} />, label: loggingOut ? 'Đang đăng xuất…' : 'Đăng xuất', disabled: loggingOut },
                    ],
                    onClick: ({ key }) => { if (key === 'logout') void signOut() },
                  }}
                >
                  <button className="account-menu-trigger" type="button" aria-label={`Menu tài khoản ${session.user.fullName}`}>
                    <Avatar className="account-menu-avatar" size={42}>
                      {session.user.fullName.trim().split(/\s+/).filter(Boolean).slice(-2).map(part => part[0]).join('').toUpperCase() || 'U'}
                    </Avatar>
                    <span className="account-menu-identity">
                      <strong>{session.user.fullName}</strong>
                      <small>{session.user.roles.includes('ADMIN') ? 'Quản trị viên' : 'Khách hàng'}</small>
                    </span>
                    <span className="account-menu-chevron"><Icon name="chevron" size={14} /></span>
                  </button>
                </Dropdown>
              ) : (
                <>
                  <Link href="/login" className={path === '/login' ? 'active' : ''}>Đăng nhập</Link>
                  <Link href="/register" className={path === '/register' ? 'active' : ''}>Tạo tài khoản</Link>
                </>
              )}
            </nav>
          </div>
        </div>
      </header>

      <Suspense fallback={<div className="loading-state" role="status"><Spin />Đang tải trang…</div>}>
        {page}
      </Suspense>


      <footer className="site-footer">
        <span>© {new Date().getFullYear()} 3T Coffee</span>
      </footer>
      {path !== '/admin' && !path.startsWith('/admin/') && <ChatWidget key={`${session?.user.id ?? 'guest'}-${getGeneration()}`} />}
    </div>
  )
}

export default function App() {
  return (
    <AuthProvider>
      <CartProvider>
        <Application />
      </CartProvider>
    </AuthProvider>
  )
}
