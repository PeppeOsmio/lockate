# Shared by every unit: the state stays next to the unit (not committed)
remote_state {
  backend = "local"
  generate = {
    path      = "backend.tf"
    if_exists = "overwrite"
  }
  config = {
    path = "${get_terragrunt_dir()}/terraform.tfstate"
  }
}

inputs = {
  dockerhub_user = get_env("DOCKERHUB_USERNAME", "")
}
