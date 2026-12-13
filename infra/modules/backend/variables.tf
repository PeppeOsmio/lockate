variable "project_id" {
  type = string
}

variable "region" {
  type        = string
  description = "Where Cloud Run and Cloud Scheduler run; must offer Cloud Run domain mapping"
}

variable "dockerhub_user" {
  type        = string
  description = "The Docker Hub namespace the release workflow publishes to (DOCKERHUB_USERNAME)"
}

variable "image_version" {
  type        = string
  description = "The release version of lockate-backend to run, like 1.2.3"
}

variable "supabase_ref" {
  type        = string
  description = "The Supabase project ref: the database user is postgres.<ref>"
}

variable "supabase_pooler_host" {
  type        = string
  description = "The shared pooler's host from the Supabase dashboard, like aws-0-eu-central-1.pooler.supabase.com"
}

variable "push_relay_url" {
  type = string
}

variable "admin_ui_origin" {
  type        = string
  description = "The only origin CORS allows on the admin API"
}

variable "require_api_key" {
  type    = bool
  default = false
}

variable "domain" {
  type        = string
  default     = ""
  description = "The custom domain mapped to the service, verified by the account that applies; empty maps none"
}

variable "max_instances" {
  type        = number
  default     = 1
  description = "Per revision: while a deploy drains the old one, both run. In session mode the Supabase pooler admits only its pool size (15 on the free plan) of clients, and each instance opens up to db_pool_size"
}

variable "db_pool_size" {
  type        = number
  default     = 5
  description = "Hikari's maximum pool size; LISTEN and NOTIFY each hold one of its connections"
}
