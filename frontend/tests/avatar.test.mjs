import test from 'node:test'
import assert from 'node:assert/strict'
import { isUploadedAvatar, validateAvatarFile, AVATAR_MAX_INPUT_BYTES } from '../src/services/avatar.ts'

test('only jpeg, png and webp avatars under the size limit are accepted', () => {
  for (const type of ['image/jpeg', 'image/png', 'image/webp']) assert.equal(validateAvatarFile({ type, size: 1000 }), '')
  assert.ok(validateAvatarFile({ type: 'image/svg+xml', size: 1000 }))
  assert.ok(validateAvatarFile({ type: 'application/pdf', size: 1000 }))
  assert.equal(validateAvatarFile({ type: 'image/png', size: AVATAR_MAX_INPUT_BYTES }), '')
  assert.ok(validateAvatarFile({ type: 'image/png', size: AVATAR_MAX_INPUT_BYTES + 1 }))
})

test('uploaded avatars are served by the app while Google pictures stay external', () => {
  assert.equal(isUploadedAvatar('/api/users/me/avatar?v=1'), true)
  assert.equal(isUploadedAvatar('https://lh3.googleusercontent.com/a/photo'), false)
  assert.equal(isUploadedAvatar(null), false)
  assert.equal(isUploadedAvatar(undefined), false)
})
