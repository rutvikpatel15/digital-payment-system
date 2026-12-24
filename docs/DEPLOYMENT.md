# Local deployment

Copy `.env.example` to `.env` and replace the PostgreSQL, JWT, and Grafana placeholders. From backend run `./mvnw clean verify`, then return to the repository root for `docker compose up --build -d`. On Windows from backend use `.\mvnw.cmd clean verify`. Stop with `docker compose down`; do not use `down -v` unless you intentionally want to remove local data. The gateway is `http://localhost:8080` and the frontend is `http://localhost:5173`. This configuration has not been runtime validated because Docker is unavailable here.

Kubernetes application templates are in `kubernetes/applications.yaml`. Replace image and secret placeholders, provide PostgreSQL, Kafka, and Redis under the DNS names in the ConfigMap, then validate with `kubectl apply --dry-run=client -f kubernetes/applications.yaml` before deployment. These manifests are unvalidated here. This Compose file is for local synthetic data only.

