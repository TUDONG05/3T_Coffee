import { lazy, Suspense, useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { Badge, Button, Dropdown, Spin } from 'antd'
import { ShoppingCartOutlined } from '@ant-design/icons'
import { AuthProvider, useAuth } from './context/AuthContext'
import { CartProvider, useCart } from './context/CartContext'
import { Icon } from './components/ui'
import UserAvatar from './components/UserAvatar'
import { Link, Redirect, navigate, safeNext, useRoute, withNext } from './components/navigation'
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
const AdminStatisticsPage = lazy(() => import('./pages/AdminStatisticsPage'))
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
        <div className="hero-copy">
          <p className="hero-brand">3T Coffee · Rang xay mỗi ngày</p>
          <h1 id={dialogOpen ? 'home-title' : 'page-title'} tabIndex={-1}>
            Một tách cà phê.<br />Một khoảng bình yên.
          </h1>
          <p className="hero-description">
            Từ phin truyền thống đậm vị đến espresso thanh tao, pha mới theo từng đơn và thanh toán VietQR tức thì.
          </p>
          <div className="hero-actions">
            <Link className="hero-cta" href="/menu">Khám phá thực đơn</Link>
          </div>
        </div>
        <figure className="hero-visual">
          <img
            src="/images/hero-coffee.jpg"
            alt="Ly espresso nóng và cà phê sữa đá 3T Coffee trên khay đá travertine"
            width={1200}
            height={900}
          />
        </figure>
      </section>
      <section id="coffee-menu" className="coffee-intro" aria-labelledby="menu-title">
        <div className="coffee-intro-head">
          <div>
            <h2 id="menu-title">Cà phê cho mỗi ngày</h2>
            <p>Từ vị cà phê đậm đà đến một ly sữa dịu nhẹ, luôn có một hương vị dành cho bạn.</p>
          </div>
          <Link href="/menu" className="coffee-intro-link">
            <Icon name="cup" size={20} />
            <span>Xem thực đơn chi tiết →</span>
          </Link>
        </div>
        <div className="coffee-pillars">
          <article className="coffee-pillar">
            <strong>Pha mới theo từng đơn</strong>
            <p>Cân chỉnh độ đậm, đá và ghi chú riêng cho từng ly trước khi rời quầy.</p>
          </article>
          <article className="coffee-pillar">
            <strong>Giao nhanh &amp; Freeship từ 200k</strong>
            <p>Đóng gói chống tràn cẩn thận, theo dõi trạng thái trực tiếp trong tài khoản.</p>
          </article>
          <article className="coffee-pillar">
            <strong>Thanh toán VietQR tức thì</strong>
            <p>Quét mã từ mọi ứng dụng ngân hàng, hệ thống tự động xác nhận ngay khi tiền về.</p>
          </article>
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
  const [collapsed, setCollapsed] = useState(() => localStorage.getItem('sidebar-collapsed') === '1')
  const [railOpen, setRailOpen] = useState(false)
  const [narrow, setNarrow] = useState(() => window.matchMedia('(max-width: 900px)').matches)
  useEffect(() => {
    const query = window.matchMedia('(max-width: 900px)')
    const sync = () => { setNarrow(query.matches); setRailOpen(false) }
    query.addEventListener('change', sync)
    return () => query.removeEventListener('change', sync)
  }, [])
  const expanded = narrow ? railOpen : !collapsed
  function toggleSidebar() {
    if (narrow) {
      setRailOpen((value) => !value)
      return
    }
    setCollapsed((value) => {
      localStorage.setItem('sidebar-collapsed', value ? '0' : '1')
      return !value
    })
  }

  return (
    <main id="main-content" className={`${isAdminArea ? 'account-layout account-layout-admin' : 'account-layout'}${collapsed ? ' sidebar-collapsed' : ''}${railOpen ? ' rail-open' : ''}`}>
      <aside className="account-sidebar" onClick={(event) => { if ((event.target as HTMLElement).closest('a')) setRailOpen(false) }}>
        <div className="sidebar-sticky">
        <button type="button" className="sidebar-toggle" onClick={toggleSidebar} aria-expanded={expanded}
          aria-label={expanded ? 'Thu gọn thanh bên' : 'Mở rộng thanh bên'} title={expanded ? 'Thu gọn' : 'Mở rộng'}>
          <Icon name="chevron" size={16} /><span className="nav-label">Thu gọn</span>
        </button>
        <nav aria-label={isAdminArea ? 'Quản trị' : 'Tài khoản'} className="account-nav">
          {!isAdminArea && <>
          <Link
            href="/account"
            className={path === '/account' ? 'active' : ''}
            aria-current={path === '/account' ? 'page' : undefined}
           title={'Thông tin cá nhân'}>
            <Icon name="user" /><span className="nav-label">Thông tin cá nhân</span>
          </Link>



          {session?.user.passwordLoginEnabled !== false && (
            <Link
              href="/account/password"
              className={path === '/account/password' ? 'active' : ''}
              aria-current={path === '/account/password' ? 'page' : undefined}
             title={'Đổi mật khẩu'}>
              <Icon name="lock" /><span className="nav-label">Đổi mật khẩu</span>
            </Link>
          )}

          </>}

          {isAdmin && isAdminArea && (
            <>
              <Link
                href="/admin/orders"
                className={path === '/admin' || path === '/admin/orders' ? 'active' : ''}
                aria-current={path === '/admin' || path === '/admin/orders' ? 'page' : undefined}
               title={'Quản lý đơn hàng'}>
                <Icon name="receipt" /><span className="nav-label">Quản lý đơn hàng</span>
              </Link>
              <Link
                href="/admin/products"
                className={path === '/admin/products' ? 'active' : ''}
                aria-current={path === '/admin/products' ? 'page' : undefined}
               title={'Quản lý sản phẩm'}>
                <Icon name="cup" /><span className="nav-label">Quản lý sản phẩm</span>
              </Link>
              <Link
                href="/admin/categories"
                className={path === '/admin/categories' ? 'active' : ''}
                aria-current={path === '/admin/categories' ? 'page' : undefined}
               title={'Quản lý danh mục'}>
                <Icon name="tag" /><span className="nav-label">Quản lý danh mục</span>
              </Link>
              <Link
                href="/admin/customers"
                className={path === '/admin/customers' ? 'active' : ''}
                aria-current={path === '/admin/customers' ? 'page' : undefined}
               title={'Quản lý người dùng'}>
                <Icon name="users" /><span className="nav-label">Quản lý người dùng</span>
              </Link>
              <Link
                href="/admin/knowledge"
                className={path === '/admin/knowledge' ? 'active' : ''}
                aria-current={path === '/admin/knowledge' ? 'page' : undefined}
               title={'Tài liệu tri thức'}>
                <Icon name="book" /><span className="nav-label">Tài liệu tri thức</span>
              </Link>
              <Link href="/admin/statistics" className={path === '/admin/statistics' ? 'active' : ''}
                aria-current={path === '/admin/statistics' ? 'page' : undefined} title={'Thống kê'}>
                <Icon name="chart" /><span className="nav-label">Thống kê</span>
              </Link>
            </>
          )}
        </nav>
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
  const isAdmin = !!session?.user.roles.includes('ADMIN')
  const { items, isCartOpen, setIsCartOpen } = useCart()
  const productCount = new Set(items.map(item => item.productId)).size
  const [loggingOut, setLoggingOut] = useState(false)
  const isPrivate = path.startsWith('/account') || path.startsWith('/admin') || path === '/oder' || detailOrderId !== null
  const view = path.slice(1)
  const isAuth = ['login', 'register', 'forgot-password', 'reset-password'].includes(view)
  const backdropPath = useRef('/')
  if (!isAuth) backdropPath.current = path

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
      '/admin/customers': 'Quản lý người dùng',
      '/admin/statistics': 'Thống kê',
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
    page = <Redirect to={safeNext(new URLSearchParams(location.search).get('next')) ?? '/account'} />
  } else if (isAuth) {
    const back = backdropPath.current
    const backdrop = back === '/menu' ? <MenuPage />
      : back === '/cart' ? <CartPage />
      : /^\/products\/[1-9]\d*$/.test(back) ? <ProductDetailPage key={back} id={Number(back.split('/')[2])}/>
      : <LandingPage dialogOpen />
    page = <>{backdrop}<AuthPage key={route} view={view as AuthView} /></>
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
    path === '/admin/knowledge' ||
    path === '/admin/statistics'
  ) {
    page = (
      <AccountLayout path={path}>
        {path.startsWith('/admin') ? (
          session?.user.roles.includes('ADMIN') ? (
            path === '/admin' || path === '/admin/orders' ? <AdminOrdersPage />
            : path === '/admin/products' ? <AdminProductsPage />
            : path === '/admin/categories' ? <AdminCategoriesPage />
            : path === '/admin/statistics' ? <AdminStatisticsPage key={`${session?.user.id}-${getGeneration()}`} />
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
              {session && (
                <Link href="/oder" className={path === '/oder' || detailOrderId !== null ? 'active' : ''}>Đơn hàng</Link>
              )}
            </nav>
          </div>

          <div className="header-actions">
            <Button
              type="text"
              className="header-cart-btn"
              onClick={() => navigate('/cart')}
              aria-label={`Giỏ hàng (${productCount} sản phẩm)`}
            >
              <Badge count={productCount} size="small" offset={[2, -2]} className="header-cart-badge">
                <ShoppingCartOutlined style={{ fontSize: 20, color: '#202020' }} />
              </Badge>
              <span>Giỏ hàng</span>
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
                      { key: 'orders', icon: <Icon name="receipt" size={18} />, label: <Link href="/oder">Đơn hàng của tôi</Link> },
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
                    <UserAvatar className="account-menu-avatar" size={42} avatarUrl={session.user.avatarUrl}
                      fallback={session.user.fullName.trim().split(/\s+/).filter(Boolean).slice(-2).map(part => part[0]).join('').toUpperCase() || 'U'}/>
                    <span className="account-menu-identity">
                      <strong>{session.user.fullName}</strong>
                      <small>{session.user.roles.includes('ADMIN') ? 'Quản trị viên' : 'Khách hàng'}</small>
                    </span>
                    <span className="account-menu-chevron"><Icon name="chevron" size={14} /></span>
                  </button>
                </Dropdown>
              ) : (
                <>
                  <Link href={withNext('/login', route)} className={path === '/login' ? 'active' : ''}>Đăng nhập</Link>
                  <Link href={withNext('/register', route)} className={path === '/register' ? 'active' : ''}>Tạo tài khoản</Link>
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
        <span>© {new Date().getFullYear()} 3T Coffee — Cà phê rang xay mỗi ngày</span>
      </footer>
      {path !== '/admin' && !path.startsWith('/admin/')
        ? <ChatWidget key={`${session?.user.id ?? 'guest'}-${getGeneration()}`} admin={isAdmin} switchable={isAdmin} />
        : session && isAdmin && <ChatWidget admin key={`admin-${session.user.id}-${getGeneration()}`} />}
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
