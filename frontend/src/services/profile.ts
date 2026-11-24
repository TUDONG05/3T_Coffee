import type { UserInfo } from '../types'

export function profileValues(user: Pick<UserInfo, 'fullName' | 'phone' | 'deliveryAddress'>) {
  return { fullName: user.fullName, phone: user.phone ?? '', deliveryAddress: user.deliveryAddress ?? '' }
}

export function validateProfile(profile: ReturnType<typeof profileValues>) {
  const phone = profile.phone.trim()
  return {
    fullName: !profile.fullName.trim() ? 'Vui lòng nhập họ và tên.'
      : profile.fullName.trim().length > 150 ? 'Họ và tên không được vượt quá 150 ký tự.' : '',
    phone: phone.length > 30 ? 'Số điện thoại không được vượt quá 30 ký tự.'
      : !phone || /^\+?[0-9 ()-]+$/.test(phone) && /^[0-9]{9,15}$/.test(phone.replace(/[^0-9]/g, ''))
      ? '' : 'Số điện thoại không hợp lệ (9–15 chữ số).',
  }
}
