import { lazy, Suspense, useEffect, useState } from 'react'
import type { ReactNode } from 'react'
import { Avatar, Badge, Button, Spin } from 'antd'
import { ShoppingCartOutlined } from '@ant-design/icons'
import { AuthProvider, useAuth } from './context/AuthContext'
import { CartProvider, useCart } from './context/CartContext'
import { Icon } from './components/ui'
import { Link, Redirect, navigate, useRoute } from './components/navigation'
import { orderDetailId } from './services/orderNavigation'
import AuthPage from './pages/AuthPage'
import type { AuthView } from './pages/AuthPage'
import AccountPage from './pages/AccountPage'

const CustomersPage = lazy(() => import('./pages/CustomersPage'))
const AdminProductsPage = lazy(() => import('./pages/AdminProductsPage'))
const AdminCategoriesPage = lazy(() => import('./pages/AdminCategoriesPage'))
const AdminOrdersPage = lazy(() => import('./pages/AdminOrdersPage'))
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
  onLogout,
  pending,
  children,
}: {
  path: string
  onLogout: () => void
  pending: boolean
  children: ReactNode
}) {
  const { session } = useAuth()
  const isAdmin = session?.user.roles.includes('ADMIN')
  const name = session?.user.fullName.trim().split(/\s+/).at(-1) || 'bạn'

  return (
    <main id="main-content" className="account-layout">
      <aside className="account-sidebar">
        <div className="sidebar-welcome">
          <Avatar className="sidebar-avatar" size={62}>
            {name.charAt(0).toUpperCase()}
          </Avatar>
          <span>Chào {name},</span>
          <strong>Mừng bạn trở lại.</strong>
          <small>{isAdmin ? 'Không gian quản trị' : 'Không gian của bạn'}</small>
        </div>

        <nav aria-label="Tài khoản" className="account-nav">
          <Link
            href="/account"
            className={path === '/account' ? 'active' : ''}
            aria-current={path === '/account' ? 'page' : undefined}
          >
            <Icon name="user" />Thông tin cá nhân<Icon name="chevron" size={15} />
          </Link>

          <Link
            href="/account/orders"
            className={path === '/account/orders' || orderDetailId(path) !== null ? 'active' : ''}
            aria-current={path === '/account/orders' ? 'page' : orderDetailId(path) !== null ? 'location' : undefined}
          >
            <Icon name="cup" />Đơn hàng của tôi<Icon name="chevron" size={15} />
          </Link>

          {session?.user.passwordLoginEnabled !== false && (
            <Link
              href="/account/password"
              className={path === '/account/password' ? 'active' : ''}
              aria-current={path === '/account/password' ? 'page' : undefined}
            >
              <Icon name="lock" />Đổi mật khẩu<Icon name="chevron" size={15} />
            </Link>
          )}

          {isAdmin && (
            <>
              <Link
                href="/admin/orders"
                className={path === '/admin/orders' ? 'active' : ''}
                aria-current={path === '/admin/orders' ? 'page' : undefined}
              >
                <Icon name="cup" />Quản lý đơn hàng<Icon name="chevron" size={15} />
              </Link>
              <Link
                href="/admin/products"
                className={path === '/admin/products' ? 'active' : ''}
                aria-current={path === '/admin/products' ? 'page' : undefined}
              >
                <Icon name="cup" />Quản lý sản phẩm<Icon name="chevron" size={15} />
              </Link>
              <Link
                href="/admin/categories"
                className={path === '/admin/categories' ? 'active' : ''}
                aria-current={path === '/admin/categories' ? 'page' : undefined}
              >
                <Icon name="shield" />Quản lý danh mục<Icon name="chevron" size={15} />
              </Link>
              <Link
                href="/admin/customers"
                className={path === '/admin/customers' ? 'active' : ''}
                aria-current={path === '/admin/customers' ? 'page' : undefined}
              >
                <Icon name="users" />Tài khoản khách hàng<Icon name="chevron" size={15} />
              </Link>
            </>
          )}
        </nav>

        <div className="sidebar-bottom">
          <div className="sidebar-coffee">
            <Icon name="cup" size={29} />
            <p>Một ngày đẹp trời<br />bắt đầu từ một ly cà phê.</p>
          </div>
          <Button
            type="text"
            className="account-logout"
            onClick={onLogout}
            loading={pending}
            disabled={pending}
          >
            <Icon name="logout" size={18} />
            {pending ? 'Đang đăng xuất…' : 'Đăng xuất'}
          </Button>
        </div>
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
  const isPrivate = path.startsWith('/account') || path.startsWith('/admin')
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
      '/': 'Trang chủ',
      '/menu': 'Thực đơn',
      '/cart': 'Giỏ hàng',
      '/login': 'Đăng nhập',
      '/register': 'Đăng ký',
      '/forgot-password': 'Quên mật khẩu',
      '/reset-password': 'Đặt lại mật khẩu',
      '/account': 'Thông tin cá nhân',
      '/account/orders': 'Đơn hàng của tôi',
      '/account/password': 'Đổi mật khẩu',
      '/admin/orders': 'Quản lý đơn hàng',
      '/admin/products': 'Quản lý sản phẩm',
      '/admin/categories': 'Quản lý danh mục',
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
  } else if (
    path === '/account' ||
    path === '/account/orders' ||
    detailOrderId !== null ||
    path === '/account/password' ||
    path === '/admin/orders' ||
    path === '/admin/customers' ||
    path === '/admin/products' ||
    path === '/admin/categories'
  ) {
    page = (
      <AccountLayout path={path} onLogout={signOut} pending={loggingOut}>
        {path.startsWith('/admin') ? (
          session?.user.roles.includes('ADMIN') ? (
            path === '/admin/orders' ? <AdminOrdersPage />
            : path === '/admin/products' ? <AdminProductsPage />
            : path === '/admin/categories' ? <AdminCategoriesPage />
            : <CustomersPage />
          ) : (
            <div className="content-card forbidden">
              <Icon name="shield" size={40} />
              <h1 id="page-title" tabIndex={-1}>Bạn chưa có quyền truy cập</h1>
              <p>Trang này dành cho quản trị viên.</p>
              <Button type="primary" href="/account">Về tài khoản của tôi</Button>
            </div>
          )
        ) : detailOrderId !== null ? (
          <OrderDetailPage key={`${session?.user.id}-${getGeneration()}-${detailOrderId}`} orderId={detailOrderId}/>
        ) : path === '/account/orders' ? (
          <OrdersPage key={`${session?.user.id}-${getGeneration()}`} />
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
                <Link className="header-account" href="/account">
                  <Icon name="user" size={17} />
                  <span>{session.user.fullName}</span>
                </Link>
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
