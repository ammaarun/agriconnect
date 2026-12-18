# AgriConnect — Production Deployment Guide (Phase 20)

This guide deploys **PostgreSQL 17**, the **Spring Boot 4.1.2 / Java 21 backend**, and the **React + Vite frontend** using environment variables (`application-prod.properties`) and zero hardcoded secrets.

---

## 1. PostgreSQL 17 Database (Neon / Supabase / Render PostgreSQL)

1. Provision a PostgreSQL database (version 15–17).
2. Note the JDBC connection details:
   - `JDBC_DATABASE_URL`: `jdbc:postgresql://<HOST>:<PORT>/<DB_NAME>?sslmode=require`
   - `JDBC_DATABASE_USERNAME`: `<db_user>`
   - `JDBC_DATABASE_PASSWORD`: `<db_password>`
3. Leave schema creation to **Flyway** (`V1`–`V8` run automatically on backend startup; `spring.jpa.hibernate.ddl-auto=validate`).

---

## 2. Spring Boot Backend (`D:\AgriConnect\backend`)

The included multi-stage [Dockerfile](../../backend/Dockerfile) compiles the JAR and launches it with `SPRING_PROFILES_ACTIVE=prod` and `-XX:MaxRAMPercentage=75.0`.

### Deploy to Render / Railway / Koyeb (Docker Web Service)
- **Root Directory**: `backend`
- **Health Check Path**: `/api/health`
- **Required Environment Variables**:
  - `SPRING_PROFILES_ACTIVE=prod`
  - `JDBC_DATABASE_URL`
  - `JDBC_DATABASE_USERNAME`
  - `JDBC_DATABASE_PASSWORD`
  - `APP_JWT_SECRET` (Base64-encoded 256-bit+ secret)
  - `APP_CORS_ALLOWED_ORIGINS` (your deployed frontend origin, e.g. `https://agriconnect.vercel.app`)
- **Bootstrap & Integration Environment Variables**:
  - `APP_ADMIN_EMAIL` & `APP_ADMIN_PASSWORD` (10–72 chars with letter + digit, seeds initial `ADMIN` if missing)
  - `APP_MEKO_MCP_URL=https://mcp.mekodata.ai/mcp`
  - `APP_MEKO_API_KEY=mko_tkn_...`
  - `APP_GEMINI_API_KEY` *(optional)*
  - `APP_RAZORPAY_KEY_ID` & `APP_RAZORPAY_KEY_SECRET` *(for online payment tests/live mode)*

Verify after startup:
- `GET https://<backend-host>/api/health` -> `{"status":"UP","service":"agriconnect-backend"}`

---

## 3. React Frontend (`D:\AgriConnect\frontend`)

Includes SPA rewrite rules for **Vercel** ([vercel.json](../../frontend/vercel.json)) and **Netlify** ([_redirects](../../frontend/public/_redirects)).

1. Import the GitHub repo in **Vercel** or **Netlify**.
2. Configure build settings:
   - **Root Directory**: `frontend`
   - **Build Command**: `npm run build`
   - **Output Directory**: `dist`
   - **Environment Variable**:
     - `VITE_API_BASE_URL=https://<backend-host>/api`
3. Deploy, then copy the live `https://...` frontend URL into the backend's `APP_CORS_ALLOWED_ORIGINS` environment variable.

---

## 4. Free-Tier Limitations & Production Notes

1. **Cold Starts**: Free web services (e.g. Render free tier) sleep after ~15 minutes of inactivity; the first API call after idle can take **30–60 seconds**.
2. **Ephemeral Disk for Product Images**: Free container tiers wipe local disk on restart/redeploy, so files uploaded to `/app/uploads/product-images` are not durable without attaching a persistent disk or moving storage to object storage (S3 / Cloudinary / R2).
3. **Container Memory (512 MB RAM)**: `-XX:MaxRAMPercentage=75.0` keeps the JVM within 512 MB containers; avoid raising `DB_POOL_MAX` above `5` on free-tier PostgreSQL plans.
4. **PostgreSQL Free Limits**: Free database tiers impose row/storage caps (typically 500 MB – 1 GB) and limited concurrent connections.
5. **Payment & External APIs**: Keep Razorpay in Test Mode until business KYC is approved; monitor Meko Cloud datapack/storage limits on your `mko_tkn_...` plan.
