/** Format older inline price lists as plain text; never interpret assistant HTML. */
export function formatChatAnswer(text: string): string {
  if (text.includes('\n')) return text
  const items = [...text.matchAll(/([^:\n,;()]+?)\s*\(([\d][\d.,\s]*(?:đồng|VND|đ|₫))\)/gi)]
  if (items.length < 2) return text
  for (let index = 1; index < items.length; index++) {
    const previous = items[index - 1]
    const gap = text.slice(previous.index! + previous[0].length, items[index].index)
    if (!/^[\s,;]*$/.test(gap)) return text
  }
  const prefix = text.slice(0, items[0].index).trim()
  const last = items[items.length - 1]
  const suffix = text.slice(last.index! + last[0].length).trim()
  const lines = items.map(item => `• ${item[1].trim().replace(/^và\s+/i, '')} — ${item[2].trim()}`)
  return [prefix, lines.join('\n'), suffix === '.' ? '' : suffix].filter(Boolean).join('\n\n')
}

export interface ChatSegment { text: string; bold: boolean }

/** Turn **bold** markers into segments so the widget can render real bold text without showing the asterisks. */
export function splitBold(text: string): ChatSegment[] {
  const segments: ChatSegment[] = []
  let last = 0
  for (const match of text.matchAll(/\*\*([^*\n]+?)\*\*/g)) {
    if (match.index! > last) segments.push({ text: text.slice(last, match.index), bold: false })
    segments.push({ text: match[1], bold: true })
    last = match.index! + match[0].length
  }
  if (last < text.length) segments.push({ text: text.slice(last), bold: false })
  // Any marker left over is unbalanced; drop it rather than show stray asterisks.
  return segments.map(segment => segment.bold ? segment : { ...segment, text: segment.text.replace(/\*\*/g, '') })
}
