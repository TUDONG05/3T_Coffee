import { useEffect, useRef, useState } from 'react'
import { Alert, Button, Descriptions, Empty, Form, Input, Modal, Popconfirm, Spin, Table, Tag } from 'antd'
import type { TableColumnsType } from 'antd'
import { DeleteOutlined, DownloadOutlined, EyeOutlined, FileTextOutlined, ReloadOutlined, SearchOutlined, UploadOutlined } from '@ant-design/icons'
import { useAuth } from '../context/AuthContext'
import { Notice, getError } from '../components/ui'
import { ApiError } from '../services/api'
import type { ChatReply } from '../services/chatConversation'
import { formatChatAnswer, splitBold } from '../services/chatFormatting'
import { prepareKnowledgeFiles, uploadKnowledgeFiles } from '../services/knowledgeUpload'
import type { KnowledgeUploadEntry } from '../services/knowledgeUpload'
import './knowledge.css'

type DocumentStatus = 'QUEUED' | 'PROCESSING' | 'READY' | 'FAILED' | 'DELETING'
interface KnowledgeDocument {
  id: number; title: string; description: string | null; filename: string; contentType: string
  fileSize: number; status: DocumentStatus; errorMessage: string | null; chunkCount: number
  deletionRequested: boolean; embeddingModel: string | null; embeddingDimensions: number | null
  createdAt: string; updatedAt: string; textPreview?: string
}
interface DocumentPage { content: KnowledgeDocument[]; totalElements: number; totalPages: number }
interface KnowledgeConfig { embeddingConfigured: boolean; embeddingModel: string; dimensions: number; vectorStoreConfigured: boolean }

const statuses: Record<DocumentStatus, { label: string; color: string }> = {
  QUEUED: { label: 'Chờ xử lý', color: 'default' }, PROCESSING: { label: 'Đang lập chỉ mục', color: 'processing' },
  READY: { label: 'Sẵn sàng', color: 'success' }, FAILED: { label: 'Xử lý lỗi', color: 'error' }, DELETING: { label: 'Đang xóa', color: 'warning' },
}
const pending = (status: DocumentStatus) => ['QUEUED', 'PROCESSING', 'DELETING'].includes(status)
const formatSize = (size: number) => size < 1024 * 1024 ? `${Math.max(1, Math.ceil(size / 1024))} KB` : `${(size / 1024 / 1024).toFixed(1)} MB`
const formatDate = (value: string) => {
  const date = new Date(/(?:Z|[+-]\d{2}:?\d{2})$/i.test(value) ? value : `${value}Z`)
  return Number.isNaN(date.getTime()) ? '—' : new Intl.DateTimeFormat('vi-VN', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Asia/Ho_Chi_Minh' }).format(date)
}
const needsReindex = (document: KnowledgeDocument, config: KnowledgeConfig | null) => document.status === 'READY' && !!config?.embeddingConfigured
  && (document.embeddingModel !== config.embeddingModel || document.embeddingDimensions !== config.dimensions)

export default function AdminKnowledgePage() {
  const { api, session, getGeneration } = useAuth()
  const [data, setData] = useState<DocumentPage | null>(null)
  const [input, setInput] = useState('')
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const [pageSize, setPageSize] = useState(10)
  const [revision, setRevision] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [config, setConfig] = useState<KnowledgeConfig | null>(null)
  const [configError, setConfigError] = useState('')
  const [uploadOpen, setUploadOpen] = useState(false)
  const [description, setDescription] = useState('')
  const [files, setFiles] = useState<KnowledgeUploadEntry[]>([])
  const [formError, setFormError] = useState('')
  const [saving, setSaving] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [detail, setDetail] = useState<KnowledgeDocument | null>(null)
  const [detailLoading, setDetailLoading] = useState(false)
  const [detailError, setDetailError] = useState('')
  const [retrievalOpen, setRetrievalOpen] = useState(false)
  const [question, setQuestion] = useState('')
  const [reply, setReply] = useState<ChatReply | null>(null)
  const [retrievalLoading, setRetrievalLoading] = useState(false)
  const [retrievalError, setRetrievalError] = useState('')
  const mounted = useRef(false)
  const listFlight = useRef(false)
  const detailRequest = useRef(0)
  const searchRequest = useRef(0)
  const mutationFlight = useRef(false)
  const fileInput = useRef<HTMLInputElement>(null)
  const owner = session?.user.id

  useEffect(() => { mounted.current = true; return () => { mounted.current = false; detailRequest.current++; searchRequest.current++ } }, [owner])
  useEffect(() => {
    const timer = window.setTimeout(() => { setPage(0); setQuery(input.trim()) }, input.trim() ? 300 : 0)
    return () => window.clearTimeout(timer)
  }, [input])
  useEffect(() => {
    let cancelled = false
    api.request<KnowledgeConfig>('/knowledge/config').then(value => { if (!cancelled) { setConfig(value); setConfigError('') } })
      .catch(failure => { if (!cancelled) setConfigError(getError(failure)) })
    return () => { cancelled = true }
  }, [api, owner, revision])
  useEffect(() => {
    let cancelled = false
    let timer: number | undefined
    const load = async (quiet = false) => {
      if (cancelled) return
      if (listFlight.current) { timer = window.setTimeout(() => void load(quiet), 200); return }
      listFlight.current = true
      if (!quiet) setLoading(true)
      let processing = false
      let failed = false
      try {
        const params = new URLSearchParams({ q: query, page: String(page), size: String(pageSize) })
        const result = await api.request<DocumentPage>(`/knowledge/documents?${params}`)
        if (cancelled) return
        if (page > 0 && page >= result.totalPages) { setPage(Math.max(0, result.totalPages - 1)); return }
        setData(result); setError('')
        processing = result.content.some(item => pending(item.status))
      } catch (failure) {
        if (!cancelled) {
          setError(getError(failure))
          failed = failure instanceof ApiError && (failure.status === 0 || failure.status === 429 || failure.status >= 500)
          if (failure instanceof ApiError && [401, 403].includes(failure.status)) setData(null)
        }
      }
      finally {
        listFlight.current = false
        if (!cancelled) { setLoading(false); if (processing || failed) timer = window.setTimeout(() => void load(true), 3000) }
      }
    }
    void load()
    return () => { cancelled = true; window.clearTimeout(timer) }
  }, [api, owner, page, pageSize, query, revision])

  function refresh() { setRevision(value => value + 1) }
  function openUpload() {
    setUploadOpen(true); setDescription(''); setFiles([]); setFormError('')
    if (fileInput.current) fileInput.current.value = ''
  }
  function chooseFiles(selected: FileList | null) {
    setFormError('')
    try { setFiles(prepareKnowledgeFiles(Array.from(selected ?? []))) }
    catch (failure) { setFiles([]); setFormError(getError(failure)) }
  }
  async function save() {
    if (mutationFlight.current) return
    if (!files.some(entry => ['waiting', 'failed'].includes(entry.status))) {
      setFormError('Chọn ít nhất một tệp hợp lệ chưa được tải lên.'); return
    }
    mutationFlight.current = true; setSaving(true); setFormError('')
    const generation = getGeneration()
    const current = () => mounted.current && generation === getGeneration()
    try {
      const result = await uploadKnowledgeFiles(files, async file => {
        const body = new FormData()
        body.append('file', file); body.append('title', file.name.slice(0, 200)); body.append('description', description.trim())
        await api.request('/knowledge/documents', { method: 'POST', body })
        if (current()) refresh()
      }, current, setFiles)
      if (!current()) return
      const uploaded = result.filter(entry => entry.status === 'uploaded').length
      const failed = result.filter(entry => entry.status === 'failed').length
      const invalid = result.filter(entry => entry.status === 'invalid').length
      if (uploaded) {
        setInput(''); setQuery(''); setPage(0)
        setNotice(`Đã tải lên ${uploaded} tệp. Hệ thống sẽ tạo embedding và lập chỉ mục.`)
        refresh()
      }
      if (failed || invalid) setFormError(`${failed ? `${failed} tệp tải lên lỗi. Có thể thử lại riêng các tệp lỗi.` : ''} ${invalid ? `${invalid} tệp không hợp lệ, vui lòng kiểm tra danh sách.` : ''}`.trim())
    } finally { mutationFlight.current = false; if (current()) setSaving(false) }
  }
  async function act(document: KnowledgeDocument, action: 'delete' | 'reindex' | 'download') {
    if (mutationFlight.current) return
    mutationFlight.current = true; setBusyId(document.id); setError(''); setNotice('')
    const generation = getGeneration()
    try {
      if (action === 'download') {
        const blob = await api.request<Blob>(`/knowledge/documents/${document.id}/download`, { responseType: 'blob' })
        if (!mounted.current || generation !== getGeneration()) return
        const url = URL.createObjectURL(blob); const anchor = window.document.createElement('a')
        anchor.href = url; anchor.download = document.filename; anchor.click(); window.setTimeout(() => URL.revokeObjectURL(url), 1000)
      } else {
        await api.request(`/knowledge/documents/${document.id}${action === 'reindex' ? '/reindex' : ''}`, { method: action === 'delete' ? 'DELETE' : 'POST' })
        if (!mounted.current || generation !== getGeneration()) return
        setNotice(action === 'delete' ? 'Đã xóa tài liệu và chỉ mục liên quan.' : 'Đã đưa tài liệu vào hàng đợi lập chỉ mục.'); refresh()
        if (detail?.id === document.id) setDetail(null)
      }
    } catch (failure) { if (mounted.current && generation === getGeneration()) setError(getError(failure)) }
    finally { mutationFlight.current = false; if (mounted.current && generation === getGeneration()) setBusyId(null) }
  }
  async function view(document: KnowledgeDocument) {
    const request = ++detailRequest.current
    setDetail(document); setDetailLoading(true); setDetailError('')
    try { const result = await api.request<KnowledgeDocument>(`/knowledge/documents/${document.id}`); if (mounted.current && request === detailRequest.current) setDetail(result) }
    catch (failure) { if (mounted.current && request === detailRequest.current) setDetailError(getError(failure)) }
    finally { if (mounted.current && request === detailRequest.current) setDetailLoading(false) }
  }
  async function retrieve() {
    if (!question.trim() || retrievalLoading) return
    const request = ++searchRequest.current
    setRetrievalLoading(true); setRetrievalError(''); setReply(null)
    try { const result = await api.request<ChatReply>('/chat/messages', { method: 'POST', body: { message: question.trim(), history: [] } }); if (mounted.current && request === searchRequest.current) setReply(result) }
    catch (failure) { if (mounted.current && request === searchRequest.current) setRetrievalError(getError(failure)) }
    finally { if (mounted.current && request === searchRequest.current) setRetrievalLoading(false) }
  }

  const columns: TableColumnsType<KnowledgeDocument> = [
    { title: 'Tài liệu', key: 'document', width: '32%', render: (_, document) => <div className="knowledge-document"><FileTextOutlined/><div><button type="button" className="knowledge-document-link" onClick={() => void view(document)}>{document.filename}</button><span>{formatSize(document.fileSize)}</span>{document.description && <p>{document.description}</p>}</div></div> },
    { title: 'Trạng thái', key: 'status', width: '19%', render: (_, document) => <div><Tag color={needsReindex(document, config) || document.deletionRequested && document.status === 'FAILED' ? 'warning' : statuses[document.status]?.color}>{document.deletionRequested && document.status === 'FAILED' ? 'Xóa chưa hoàn tất' : needsReindex(document, config) ? 'Cần lập chỉ mục lại' : statuses[document.status]?.label ?? document.status}</Tag>{document.deletionRequested && document.status === 'FAILED' && <p className="knowledge-row-error">Chọn Xóa để thử hoàn tất việc xóa tài liệu.</p>}{document.errorMessage && <p className="knowledge-row-error">{document.errorMessage}</p>}</div> },
    { title: 'Số đoạn', dataIndex: 'chunkCount', width: '9%', align: 'center' },
    { title: 'Cập nhật', dataIndex: 'updatedAt', width: '14%', render: formatDate },
    { title: 'Thao tác', key: 'actions', width: '26%', render: (_, document) => <div className="knowledge-actions">
      <Button aria-label={`Xem ${document.filename}`} title="Xem tài liệu" icon={<EyeOutlined/>} onClick={() => void view(document)}/>
      <Button aria-label={`Tải xuống ${document.filename}`} title="Tải xuống" icon={<DownloadOutlined/>} disabled={busyId !== null || saving} onClick={() => void act(document, 'download')}/>
      <Button aria-label={`Lập chỉ mục lại ${document.filename}`} title={document.status === 'FAILED' ? 'Thử xử lý lại' : 'Lập chỉ mục lại'} icon={<ReloadOutlined/>} disabled={document.deletionRequested || pending(document.status) || busyId !== null || saving} onClick={() => void act(document, 'reindex')}/>
      <Popconfirm title="Xóa tài liệu tri thức?" description="Tệp gốc, nội dung và các vector liên quan sẽ bị xóa." okText="Xóa tài liệu" cancelText="Hủy" okButtonProps={{ danger: true }} onConfirm={() => act(document, 'delete')}>
        <Button danger aria-label={`Xóa ${document.filename}`} title={document.deletionRequested ? 'Thử xóa lại' : 'Xóa tài liệu'} icon={<DeleteOutlined/>} disabled={pending(document.status) || busyId !== null || saving}/>
      </Popconfirm>
    </div> },
  ]
  return <section className="knowledge-page" aria-labelledby="page-title">
    <h1 id="page-title" className="sr-only" tabIndex={-1}>Tài liệu tri thức RAG</h1>
    {notice && <Notice kind="success">{notice}</Notice>}
    {error && <Notice>{error}</Notice>}
    {configError && <Alert type="warning" showIcon title={`Chưa đọc được cấu hình xử lý: ${configError}`}/>}
    {config && (!config.embeddingConfigured || !config.vectorStoreConfigured) && <Alert type="warning" showIcon title="Chưa đủ cấu hình xử lý RAG" description="Tài liệu vẫn được lưu khi tải lên. Cần cấu hình Gemini và Qdrant trên máy chủ, sau đó chọn lập chỉ mục lại cho tài liệu bị lỗi."/>}
    <div className="content-card knowledge-card">
      <div className="knowledge-toolbar">
        <label className="sr-only" htmlFor="knowledge-search">Tìm tài liệu theo tiêu đề hoặc tên tệp</label>
        <Input id="knowledge-search" value={input} onChange={event => setInput(event.target.value)} prefix={<SearchOutlined/>} placeholder="Tìm theo tiêu đề hoặc tên tệp…" allowClear maxLength={200}/>
        <Button icon={<ReloadOutlined/>} onClick={refresh} loading={loading}>Làm mới</Button>
        <Button onClick={() => setRetrievalOpen(true)}>Thử chatbot</Button>
        <Button type="primary" icon={<UploadOutlined/>} onClick={openUpload} disabled={saving || busyId !== null}>Tải tài liệu</Button>
      </div>
      <Table<KnowledgeDocument> className="knowledge-table" tableLayout="fixed" columns={columns} dataSource={data?.content ?? []} rowKey="id" loading={loading} locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={query ? 'Không tìm thấy tài liệu phù hợp' : 'Chưa có tài liệu tri thức'}/> }} pagination={{ current: page + 1, pageSize, total: data?.totalElements ?? 0, hideOnSinglePage: false, showSizeChanger: true, pageSizeOptions: [10, 20, 50], disabled: loading, onChange: (next, size) => { setPage(size === pageSize ? next - 1 : 0); setPageSize(size) }, showTotal: (total, range) => `Hiển thị ${range[0]}–${range[1]} trên ${total} tài liệu` }}/>
      {config && <div className="knowledge-config"><Tag color={config.embeddingConfigured ? 'success' : 'warning'}>Gemini: {config.embeddingConfigured ? config.embeddingModel : 'Chưa cấu hình'}</Tag><Tag color={config.vectorStoreConfigured ? 'success' : 'warning'}>Qdrant: {config.vectorStoreConfigured ? 'Đã cấu hình' : 'Chưa cấu hình'}</Tag>{config.embeddingConfigured && <span>{config.dimensions} chiều</span>}</div>}
    </div>
    <Modal open={uploadOpen} title="Tải tài liệu tri thức" onCancel={() => { if (!saving) setUploadOpen(false) }} onOk={() => void save()} okText={saving ? 'Đang tải lên…' : files.some(entry => entry.status === 'failed') ? 'Thử lại tệp lỗi' : 'Tải lên và lập chỉ mục'} okButtonProps={{ disabled: !files.some(entry => ['waiting', 'failed'].includes(entry.status)) }} cancelText={files.some(entry => entry.status === 'uploaded') ? 'Đóng' : 'Hủy'} confirmLoading={saving} closable={!saving} keyboard={!saving} mask={{ closable: !saving }} destroyOnHidden>
      {formError && <Notice>{formError}</Notice>}
      <Form layout="vertical" className="knowledge-form">
        <Form.Item label="Tài liệu" required extra="Chọn tối đa 20 tệp PDF, DOCX, TXT hoặc Markdown (.md), mỗi tệp tối đa 10 MB. PDF cần có văn bản có thể chọn/copy.">
          <input ref={fileInput} id="knowledge-file" type="file" multiple accept=".pdf,.docx,.txt,.md" onChange={event => chooseFiles(event.target.files)} disabled={saving} aria-label="Chọn nhiều tài liệu tri thức"/>
          {files.length > 0 && <ul className="knowledge-upload-list" aria-live="polite">{files.map(entry => <li key={entry.id}>
            <div><span>{entry.file.name}</span><small>{formatSize(entry.file.size)}</small></div>
            <Tag color={entry.status === 'uploaded' ? 'success' : ['invalid', 'failed'].includes(entry.status) ? 'error' : entry.status === 'uploading' ? 'processing' : 'default'}>
              {{ waiting: 'Chờ tải', invalid: 'Không hợp lệ', uploading: 'Đang tải', uploaded: 'Đã tải lên', failed: 'Tải lỗi' }[entry.status]}
            </Tag>
            {entry.error && <p>{entry.error}</p>}
          </li>)}</ul>}
        </Form.Item>
        <Form.Item label="Mô tả chung (tùy chọn)" htmlFor="knowledge-description"><Input.TextArea id="knowledge-description" value={description} maxLength={2000} rows={3} onChange={event => setDescription(event.target.value)} disabled={saving}/></Form.Item>
      </Form>
    </Modal>
    <Modal open={detail !== null} title={detail?.filename ?? 'Chi tiết tài liệu'} width={760} onCancel={() => { detailRequest.current++; setDetail(null) }} footer={<Button onClick={() => { detailRequest.current++; setDetail(null) }}>Đóng</Button>}>
      {detailLoading ? <div className="knowledge-loading"><Spin/></div> : detailError ? <Alert type="error" showIcon title={detailError}/> : detail && <>
        <Descriptions column={{ xs: 1, sm: 2 }} size="small" className="knowledge-details">
          <Descriptions.Item label="Tệp gốc">{detail.filename}</Descriptions.Item><Descriptions.Item label="Dung lượng">{formatSize(detail.fileSize)}</Descriptions.Item>
          <Descriptions.Item label="Trạng thái"><Tag color={needsReindex(detail, config) ? 'warning' : statuses[detail.status]?.color}>{detail.deletionRequested && detail.status === 'FAILED' ? 'Xóa chưa hoàn tất' : needsReindex(detail, config) ? 'Cần lập chỉ mục lại' : statuses[detail.status]?.label}</Tag></Descriptions.Item><Descriptions.Item label="Số đoạn">{detail.chunkCount}</Descriptions.Item>
          <Descriptions.Item label="Embedding">{detail.embeddingModel ? `${detail.embeddingModel} · ${detail.embeddingDimensions} chiều` : 'Chưa tạo embedding'}</Descriptions.Item><Descriptions.Item label="Cập nhật">{formatDate(detail.updatedAt)}</Descriptions.Item><Descriptions.Item label="Mô tả" span={2}>{detail.description || 'Chưa có mô tả'}</Descriptions.Item>
        </Descriptions>
        {detail.deletionRequested && detail.status === 'FAILED' && <Alert type="warning" showIcon title="Xóa tài liệu chưa hoàn tất" description="Tài liệu đang chờ xóa. Đóng cửa sổ này và chọn Xóa để thử lại; tài liệu không thể sửa hoặc lập chỉ mục lại."/>}{needsReindex(detail, config) && <Alert type="warning" showIcon title="Tài liệu cần lập chỉ mục lại theo cấu hình embedding hiện tại."/>}{detail.errorMessage && <Alert type="error" showIcon title={detail.errorMessage}/>}
        <h2 className="knowledge-subheading">Nội dung đã trích xuất</h2><pre className="knowledge-preview">{detail.textPreview || 'Chưa có nội dung đã trích xuất.'}</pre>
      </>}
    </Modal>
    <Modal open={retrievalOpen} title="Thử chatbot" width={800} onCancel={() => { searchRequest.current++; setRetrievalOpen(false); setRetrievalLoading(false) }} footer={null}>
      <form className="knowledge-retrieval-form" onSubmit={event => { event.preventDefault(); void retrieve() }}>
        <label htmlFor="knowledge-question">Nhập câu hỏi để xem câu trả lời của chatbot và các chunk tài liệu được sử dụng</label>
        <Input.TextArea id="knowledge-question" value={question} onChange={event => { setQuestion(event.target.value); setReply(null) }} disabled={retrievalLoading} maxLength={2000} rows={3} placeholder="Ví dụ: Chính sách đổi trả sản phẩm của quán là gì?"/>
        <Button htmlType="submit" type="primary" loading={retrievalLoading} disabled={!question.trim()}>Thử chatbot</Button>
      </form>
      {retrievalError && <Notice>{retrievalError}</Notice>}
      {reply && <div aria-live="polite">
        <h2 className="knowledge-subheading">Câu trả lời chatbot</h2>
        <div className="knowledge-chat-answer">{splitBold(formatChatAnswer(reply.answer)).map((part, index) => part.bold ? <strong key={index}>{part.text}</strong> : <span key={index}>{part.text}</span>)}</div>
        {reply.warnings?.map((warning, index) => <Alert key={index} type="warning" showIcon title={warning}/>)}
        <h2 className="knowledge-subheading">Chunk tài liệu được sử dụng ({reply.sources.length})</h2>
        {reply.sources.length ? <div className="knowledge-results">{reply.sources.map((source, index) => <article key={`${source.documentId}-${source.chunkIndex}-${index}`}>
          <div><strong>{source.filename || source.title}</strong><Tag>Chunk {source.chunkIndex + 1}</Tag></div>
          <small>Tài liệu #{source.documentId} · Đoạn {source.chunkIndex + 1}</small><p>{source.text}</p>
        </article>)}</div> : <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Câu trả lời không sử dụng chunk tài liệu nào."/>}
      </div>}
    </Modal>
  </section>
}
