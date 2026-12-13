include "root" {
  path = find_in_parent_folders("root.hcl")
}

terraform {
  source = "../../../modules/admin-ui"
}

inputs = {
  project_id = "lockate"
  site_id    = "lockate-admin"
  domain     = "admin.lockate.org"
}
