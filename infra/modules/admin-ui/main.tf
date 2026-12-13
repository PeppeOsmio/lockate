terraform {
  required_version = ">= 1.6"
  required_providers {
    google-beta = {
      source  = "hashicorp/google-beta"
      version = "~> 6.0"
    }
  }
}

provider "google-beta" {
  project = var.project_id
  # Bill and count quota on the environment's own project, whatever the gcloud login's quota project
  user_project_override = true
  billing_project       = var.project_id
}

resource "google_project_service" "hosting" {
  provider           = google-beta
  service            = "firebasehosting.googleapis.com"
  disable_on_destroy = false
}

# Its own site, so the project's default one stays free. Only the site and its domain are managed
# here: the files are deployed with admin_ui/deploy-hosting.sh.
resource "google_firebase_hosting_site" "admin" {
  provider   = google-beta
  site_id    = var.site_id
  depends_on = [google_project_service.hosting]
}

resource "google_firebase_hosting_custom_domain" "admin" {
  provider      = google-beta
  site_id       = google_firebase_hosting_site.admin.site_id
  custom_domain = var.domain
  # The records are created at OVH after the apply, from dns_records
  wait_dns_verification = false
}

output "default_url" {
  value = google_firebase_hosting_site.admin.default_url
}

output "dns_records" {
  description = "The records to create at OVH for the domain"
  value = flatten([
    for update in google_firebase_hosting_custom_domain.admin.required_dns_updates : [
      for desired in update.desired : [
        for record in desired.records : {
          name  = record.domain_name
          type  = record.type
          rdata = record.rdata
        }
      ]
    ]
  ])
}
