export interface UserInfo {
  id: number
  email: string
  fullName: string
  phone: string | null
  deliveryAddress: string | null
  roles: string[]
  passwordLoginEnabled: boolean
  avatarUrl?: string | null
}

export interface Session {
  accessToken: string
  refreshToken: string
  expiresIn: number
  user: UserInfo
}

export interface Account {
  id: number
  email: string
  fullName: string
  phone: string | null
  deliveryAddress: string | null
  status: 'ACTIVE' | 'LOCKED'
  role: 'ADMIN' | 'CUSTOMER'
  createdAt: string
}

export interface AccountPage {
  content: Account[]
  totalElements: number
  page: number
  size: number
}

export interface Category {
  id: number
  name: string
  slug: string
  displayOrder?: number
  productCount?: number
}

export interface Product {
  id: number
  categoryId?: number
  categoryName: string
  categorySlug: string
  name: string
  slug: string
  description: string | null
  price: number
  imageUrl: string | null
  available: boolean
  displayOrder?: number
}

export interface ProductDetail extends Product {
  averageRating: number
  totalReviews: number
}

export interface ProductPage {
  content: Product[]
  totalElements: number
  page: number
  size: number
  totalPages: number
}

export interface Review {
  id: number
  productId: number
  userId: number
  userName: string
  rating: number
  comment: string
  createdAt: string
  updatedAt?: string | null
}

export interface ReviewPage {
  content: Review[]
  totalElements: number
  page: number
  size: number
  totalPages: number
}

export interface RatingSummary {
  productId: number
  averageRating: number
  totalReviews: number
}


export interface CartItem {
  id?: number
  available?: boolean
  productId: number
  name: string
  price: number
  imageUrl: string | null
  categoryName: string
  quantity: number
  options?: string
}

export interface PaymentInfo {
  transactionCode: string
  status: string
  qrCode?: string | null
  checkoutUrl?: string | null
  vietqrUrl: string | null
  bankName: string | null
  accountNo: string | null
  accountName: string | null
  transferContent: string | null
  expiredAt?: string | null
}

export interface OrderItem {
  id: number
  productId: number
  productName: string
  productImage: string | null
  categoryName: string
  unitPrice: number
  quantity: number
  subtotal: number
  options?: string
}

export interface Order {
  id: number
  orderCode: string
  userId: number
  customerName: string
  customerPhone: string
  shippingAddress: string
  notes?: string
  paymentMethod: 'COD' | 'VIETQR' | string
  paymentStatus: 'UNPAID' | 'PAID' | 'FAILED' | 'REFUNDED' | string
  status: 'PENDING' | 'CONFIRMED' | 'PREPARING' | 'SHIPPING' | 'COMPLETED' | 'CANCELLED' | string
  subtotal: number
  shippingFee: number
  totalAmount: number
  items: OrderItem[]
  paymentInfo?: PaymentInfo | null
  createdAt: string
  updatedAt: string
}

export interface OrderPage {
  content: Order[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface PaymentTransaction {
  id: number
  transactionCode: string
  orderId: number
  orderCode: string
  userId: number
  amount: number
  paymentMethod: string
  status: string
  qrCode?: string | null
  checkoutUrl?: string | null
  vietqrUrl?: string
  bankName?: string
  accountNo?: string
  accountName?: string
  transferContent?: string
  expiredAt?: string | null
  paidAt?: string
  createdAt: string
}
