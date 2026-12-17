# Deploy (free-tier friendly)

## 1. Database (MySQL)
Create a MySQL database on Aiven, Railway or PlanetScale-compatible host. Note host, user, password.
Your JDBC URL: jdbc:mysql://HOST:PORT/DBNAME?useSSL=true&serverTimezone=UTC

## 2. Backend on Render
1. Push this folder to GitHub.
2. Render > New > Web Service > pick the repo, Root Directory `backend`, Runtime Docker.
3. Environment variables:
   DB_URL, DB_USER, DB_PASSWORD  (from step 1)
   JWT_SECRET                    (any random string, 40+ characters)
   CORS_ORIGIN                   (your Vercel URL, set after step 3)
   APP_USERS_ADMIN_PASSWORD, APP_USERS_MANAGER_PASSWORD, APP_USERS_STAFF_PASSWORD  (do not keep the defaults)
4. Deploy. Do NOT add the `demo` profile in production.

## 3. Frontend on Vercel
1. Edit `frontend/vercel.json`: replace YOUR-BACKEND.onrender.com with your Render URL.
2. Vercel > New Project > same repo, Root Directory `frontend`, Framework Vite. Deploy.
3. Copy the Vercel URL into CORS_ORIGIN on Render and redeploy the backend.

## 4. First run
Log in as admin, then POST /api/admin/accruals/run once (or wait for the nightly job) to backfill interest.
