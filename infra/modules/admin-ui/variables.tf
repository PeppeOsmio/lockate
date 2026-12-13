variable "project_id" {
  type = string
}

variable "site_id" {
  type        = string
  description = "The Hosting site, unique across Firebase: its default address is <site_id>.web.app"
}

variable "domain" {
  type = string
}
