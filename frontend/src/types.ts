export interface UserInfo {
  id: number
  email: string
  fullName: string
  phone: string | null
  deliveryAddress: string | null
  roles: string[]
  passwordLoginEnabled: boolean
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
  role: string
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
