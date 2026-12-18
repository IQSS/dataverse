#!/usr/bin/env bash
# Adds open, non-draft pull requests from people outside the core team to the
# "Ready for Triage" column of the IQSS Dataverse Project board.
#
# A pull request is skipped if:
#   1. its author is listed in .github/core-team.txt
#   2. it is already on any project board
#   3. it is a draft
#
# Set DRY_RUN=true to only print what would be added.
set -euo pipefail

OWNER="IQSS"
REPO="dataverse"
PROJECT_NUMBER=34
STATUS="Ready for Triage"
CORE_TEAM_FILE="${CORE_TEAM_FILE:-.github/core-team.txt}"
DRY_RUN="${DRY_RUN:-false}"

# Core team usernames, one per line; blank lines and # comments are ignored.
core_team=$(sed 's/#.*//' "$CORE_TEAM_FILE" | tr -d ' \r' | grep -v '^$' || true)

read -r project_id field_id option_id < <(
  gh api graphql \
    -f query='query($owner: String!, $number: Int!) {
      organization(login: $owner) {
        projectV2(number: $number) {
          id
          field(name: "Status") { ... on ProjectV2SingleSelectField { id options { id name } } }
        }
      }
    }' \
    -f owner="$OWNER" -F number="$PROJECT_NUMBER" \
    --jq ".data.organization.projectV2 | [.id, .field.id, ((.field.options[] | select(.name == \"$STATUS\") | .id) // \"\")] | @tsv"
)

if [[ -z "${option_id:-}" ]]; then
  echo "::error::Could not find a \"$STATUS\" column on project $OWNER/$PROJECT_NUMBER."
  exit 1
fi

# Open, non-draft PRs that are not on any project board: id, number, author.
candidates=$(gh api graphql --paginate \
  -f query='query($owner: String!, $repo: String!, $endCursor: String) {
    repository(owner: $owner, name: $repo) {
      pullRequests(states: OPEN, first: 100, after: $endCursor) {
        pageInfo { hasNextPage endCursor }
        nodes { id number isDraft author { login } projectItems(first: 1) { totalCount } }
      }
    }
  }' \
  -f owner="$OWNER" -f repo="$REPO" \
  --jq '.data.repository.pullRequests.nodes[]
        | select(.isDraft | not)
        | select(.projectItems.totalCount == 0)
        | [.id, .number, (.author.login // "ghost")] | @tsv')

added=0
while IFS=$'\t' read -r pr_id number author; do
  [[ -z "${pr_id:-}" ]] && continue
  if grep -qixF -- "$author" <<<"$core_team"; then
    echo "#$number by $author: core team, skipped"
    continue
  fi
  if [[ "$DRY_RUN" == "true" ]]; then
    echo "#$number by $author: would add to \"$STATUS\""
    continue
  fi
  item_id=$(gh api graphql \
    -f query='mutation($project: ID!, $content: ID!) {
      addProjectV2ItemById(input: {projectId: $project, contentId: $content}) { item { id } }
    }' \
    -f project="$project_id" -f content="$pr_id" \
    --jq '.data.addProjectV2ItemById.item.id')
  gh api graphql \
    -f query='mutation($project: ID!, $item: ID!, $field: ID!, $option: String!) {
      updateProjectV2ItemFieldValue(input: {projectId: $project, itemId: $item, fieldId: $field,
        value: {singleSelectOptionId: $option}}) { projectV2Item { id } }
    }' \
    -f project="$project_id" -f item="$item_id" -f field="$field_id" -f option="$option_id" \
    --silent
  echo "#$number by $author: added to \"$STATUS\""
  added=$((added + 1))
done <<<"$candidates"

if [[ "$DRY_RUN" == "true" ]]; then echo "Dry run, nothing added."; else echo "Done. Added $added pull request(s)."; fi
