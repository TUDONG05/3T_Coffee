import type { UserInfo } from '../types'

export function profileValues(user: Pick<UserInfo, 'fullName' | 'phone' | 'deliveryAddress'>) {
  return { fullName: user.fullName, phone: user.phone ?? '', deliveryAddress: user.deliveryAddress ?? '' }
}

export function validateProfile(profile: ReturnType<typeof profileValues>) {
  const phone = profile.phone.trim()
  return {
    fullName: profile.fullName.trim() ? '' : 'Vui lòng nhập họ và tên.',
    phone: !phone || /^\+?[0-9 ()-]+$/.test(phone) && /^[0-9]{9,15}$/.test(phone.replace(/[^0-9]/g, ''))
      ? '' : 'Số điện thoại cần từ 9–15 chữ số, có thể có dấu + ở đầu, khoảng trắng, dấu ngoặc hoặc dấu gạch ngang.',
  }
}
