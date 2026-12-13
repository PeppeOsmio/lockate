terraform {
  required_version = ">= 1.6"
  required_providers {
    google = {
      source  = "hashicorp/google"
      version = "~> 6.0"
    }
    random = {
      source  = "hashicorp/random"
      version = "~> 3.6"
    }
  }
}

provider "google" {
  project = var.project_id
  region  = var.region
  # Bill and count quota on the environment's own project, whatever the gcloud login's quota project
  user_project_override = true
  billing_project       = var.project_id
}

locals {
  apis = [
    "run.googleapis.com",
    "artifactregistry.googleapis.com",
    "secretmanager.googleapis.com",
    "cloudscheduler.googleapis.com",
    "iam.googleapis.com",
  ]
  jobs = {
    # Same time as the backend's default RETENTION_ANONYMOUS_GROUP_LOCATION_CRON, which the admin
    # overview uses to tell whether the retention is late
    retention = "0 0 * * *"
    presence  = "*/5 * * * *"
  }
}

resource "google_project_service" "apis" {
  for_each           = toset(local.apis)
  service            = each.key
  disable_on_destroy = false
}

# --- Secrets ---

# The user adds the password as a version (gcloud secrets versions add db-password --data-file=-),
# so it never passes through Terraform
resource "google_secret_manager_secret" "db_password" {
  secret_id = "db-password"
  replication {
    auto {}
  }
  depends_on = [google_project_service.apis]
}

# Generated here: their values are also in the Terraform state, which is never committed
resource "random_password" "admin_api_key" {
  length  = 48
  special = false
}

resource "random_password" "jobs_token" {
  length  = 48
  special = false
}

resource "google_secret_manager_secret" "admin_api_key" {
  secret_id = "admin-api-key"
  replication {
    auto {}
  }
  depends_on = [google_project_service.apis]
}

resource "google_secret_manager_secret_version" "admin_api_key" {
  secret      = google_secret_manager_secret.admin_api_key.id
  secret_data = random_password.admin_api_key.result
}

resource "google_secret_manager_secret" "jobs_token" {
  secret_id = "jobs-token"
  replication {
    auto {}
  }
  depends_on = [google_project_service.apis]
}

resource "google_secret_manager_secret_version" "jobs_token" {
  secret      = google_secret_manager_secret.jobs_token.id
  secret_data = random_password.jobs_token.result
}

# --- Cloud Run ---

resource "google_service_account" "backend" {
  account_id   = "backend"
  display_name = "Lockate backend"
  depends_on   = [google_project_service.apis]
}

resource "google_secret_manager_secret_iam_member" "backend" {
  for_each = {
    db_password   = google_secret_manager_secret.db_password.id
    admin_api_key = google_secret_manager_secret.admin_api_key.id
    jobs_token    = google_secret_manager_secret.jobs_token.id
  }
  secret_id = each.value
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${google_service_account.backend.email}"
}

# Cloud Run can't pull from Docker Hub directly: this repository proxies it. The relay has its own
# in its region.
resource "google_artifact_registry_repository" "dockerhub" {
  repository_id = "dockerhub"
  location      = var.region
  format        = "DOCKER"
  mode          = "REMOTE_REPOSITORY"

  remote_repository_config {
    docker_repository {
      public_repository = "DOCKER_HUB"
    }
  }

  depends_on = [google_project_service.apis]
}

resource "google_cloud_run_v2_service" "backend" {
  name                = "lockate-backend"
  location            = var.region
  ingress             = "INGRESS_TRAFFIC_ALL"
  deletion_protection = false

  template {
    service_account = google_service_account.backend.email
    # The longest Cloud Run allows: an SSE stream is one request, and the app reconnects after it
    timeout = "3600s"

    scaling {
      min_instance_count = 0
      max_instance_count = var.max_instances
    }

    containers {
      image = "${var.region}-docker.pkg.dev/${var.project_id}/${google_artifact_registry_repository.dockerhub.repository_id}/${var.dockerhub_user}/lockate-backend:${var.image_version}"

      ports {
        container_port = 3118
      }

      # CPU only while a request is open, billed per request: scaled to zero between uses, and an
      # open SSE stream is a request
      resources {
        cpu_idle = true
        limits = {
          memory = "512Mi"
          cpu    = "1"
        }
      }

      env {
        name = "DB_URL"
        # The session pooler: the direct connection is IPv6 only, and transaction mode drops LISTEN
        value = "postgresql://${var.supabase_pooler_host}:5432/postgres?sslmode=require"
      }
      env {
        name  = "DB_USERNAME"
        value = "postgres.${var.supabase_ref}"
      }
      env {
        name  = "SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE"
        value = tostring(var.db_pool_size)
      }
      # An idle instance keeps LISTEN, NOTIFY and one more connection; the rest close after a minute
      env {
        name  = "SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE"
        value = "1"
      }
      env {
        name  = "SPRING_DATASOURCE_HIKARI_IDLE_TIMEOUT"
        value = "60000"
      }
      env {
        name  = "REQUIRE_API_KEY"
        value = tostring(var.require_api_key)
      }
      env {
        name  = "PUSH_RELAY_URL"
        value = var.push_relay_url
      }
      env {
        name  = "ADMIN_UI_ORIGIN"
        value = var.admin_ui_origin
      }
      env {
        name  = "REQUEST_LOGGING_LEVEL"
        value = "INFO"
      }
      env {
        name = "DB_PASSWORD"
        value_source {
          secret_key_ref {
            secret  = google_secret_manager_secret.db_password.secret_id
            version = "latest"
          }
        }
      }
      env {
        name = "ADMIN_API_KEY"
        value_source {
          secret_key_ref {
            secret  = google_secret_manager_secret.admin_api_key.secret_id
            version = "latest"
          }
        }
      }
      env {
        name = "JOBS_TOKEN"
        value_source {
          secret_key_ref {
            secret  = google_secret_manager_secret.jobs_token.secret_id
            version = "latest"
          }
        }
      }
    }
  }

  lifecycle {
    # Cloud Run reports a service-level scaling block of zeros we don't set; the instances are
    # capped in template.scaling
    ignore_changes = [scaling]
    precondition {
      condition     = var.dockerhub_user != "" && var.image_version != ""
      error_message = "Set DOCKERHUB_USERNAME and BACKEND_VERSION to deploy the backend."
    }
  }

  depends_on = [
    google_secret_manager_secret_iam_member.backend,
    google_secret_manager_secret_version.admin_api_key,
    google_secret_manager_secret_version.jobs_token,
  ]
}

# The API is public: groups are protected by member tokens, the admin API by ADMIN_API_KEY
resource "google_cloud_run_v2_service_iam_member" "public" {
  name     = google_cloud_run_v2_service.backend.name
  location = google_cloud_run_v2_service.backend.location
  role     = "roles/run.invoker"
  member   = "allUsers"
}

# --- Jobs ---

resource "google_cloud_scheduler_job" "jobs" {
  for_each  = local.jobs
  name      = "lockate-${each.key}"
  region    = var.region
  schedule  = each.value
  time_zone = "Etc/UTC"

  # A cold start can fail a run; both jobs can run again safely
  retry_config {
    retry_count          = 3
    min_backoff_duration = "30s"
  }

  http_target {
    http_method = "POST"
    uri         = "${google_cloud_run_v2_service.backend.uri}/api/v1/jobs/${each.key}"
    # Scheduler can't read Secret Manager: the token is also in the job's configuration
    headers = {
      "X-Jobs-Token" = random_password.jobs_token.result
    }
  }

  depends_on = [google_project_service.apis]
}

# --- Domain ---

# Preview; the certificate is managed by Google once the CNAME resolves
resource "google_cloud_run_domain_mapping" "api" {
  count    = var.domain != "" ? 1 : 0
  name     = var.domain
  location = var.region

  metadata {
    namespace = var.project_id
  }

  spec {
    route_name = google_cloud_run_v2_service.backend.name
  }
}

output "url" {
  value = google_cloud_run_v2_service.backend.uri
}

output "dns_records" {
  description = "The records to create at OVH for the domain"
  value       = var.domain != "" ? google_cloud_run_domain_mapping.api[0].status[0].resource_records : null
}
