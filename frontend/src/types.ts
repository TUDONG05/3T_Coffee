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
}

export interface Product {
  id: number
  categoryName: string
  categorySlug: string
  name: string
  slug: string
  description: string | null
  price: number
  imageUrl: string | null
  available: boolean
}

export interface ProductPage {
  content: Product[]
  totalElements: number
  page: number
  size: number
  totalPages: number
}
