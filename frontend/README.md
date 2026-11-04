# 3T Coffee Frontend

Frontend React + TypeScript (Vite) cho website 3T Coffee. Xem `docs/architecture.md` để hiểu ranh giới microservice.

## Scripts

```bash
npm install   # cài dependencies
npm run dev   # dev server Vite (hot reload)
npm run build # typecheck (tsc -b) + build production vào dist/
npm run preview # chạy thử bản build production
```

## Kết nối backend

Dev server proxy `/api` → `http://localhost:8080` (gateway Nginx trong `compose.dev.yml`). Các service chạy ở port 8081–8086 và không gọi trực tiếp từ browser.

> Gateway cần route `/api/*` về đúng service. Khi backend thêm endpoint mới, giữ đồng nhất tiền tố `/api/<service>/**`.
