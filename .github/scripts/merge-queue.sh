#!/usr/bin/env bash
# Merges each pull request labeled `ready`, the one labeled first before the others, once the
# checks pass on its merge with master. One that conflicts or fails loses the label and is told why.
set -euo pipefail
shopt -s inherit_errexit

readonly RUN_URL="$GITHUB_SERVER_URL/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID"
merged=false
testing=

next_ready() {
	local ready pr labeled
	# Not `gh pr list --label`, which asks the search index, and that lags behind a label change.
	ready=$(gh api "repos/$GITHUB_REPOSITORY/pulls?state=open&base=master&per_page=100" --paginate \
		--jq '.[] | select(any(.labels[]; .name == "ready")) | .number')
	for pr in $ready; do
		labeled=$(gh api "repos/$GITHUB_REPOSITORY/issues/$pr/events" --paginate \
			--jq '.[] | select(.event == "labeled" and .label.name == "ready") | .created_at' | tail -n 1)
		echo "$labeled $pr"
	done | sort | head -n 1 | cut -d ' ' -f 2
}

# A watcher of a pull request hears of a check on its head commit, and of no label or comment.
status() {
	gh api --silent --method POST "repos/$GITHUB_REPOSITORY/statuses/$1" \
		-f context=merge-queue -f state="$2" -f description="$3" -f target_url="$RUN_URL" ||
		echo "::warning::the merge-queue status of $1 is not set to $2"
}

# Taking the label off a pull request withdraws it, also while its checks run.
labeled_ready() {
	local labeled
	labeled=$(gh api "repos/$GITHUB_REPOSITORY/issues/$1/labels" --jq 'any(.[]; .name == "ready")') || return
	if [[ $labeled != true ]]; then
		echo 'its ready label was taken off while the checks ran.'
		return 1
	fi
}

eject() {
	gh pr edit "$1" --remove-label ready
	gh pr comment "$1" --body "Taken out of the merge queue: $2

Fix it, then label the pull request \`ready\` again. The queue's run: $RUN_URL"
	status "$(gh pr view "$1" --json headRefOid --jq .headRefOid)" failure \
		"Taken out of the merge queue: see the comment on the pull request"
	testing=
}

process() {
	local pr=$1 head base tested conflicts log refused closes issue branch stacked based
	if [[ $(gh pr view "$pr" --json isDraft --jq .isDraft) == true ]]; then
		eject "$pr" "it is still a draft."
		return
	fi
	if [[ $(gh pr view "$pr" --json isCrossRepository --jq .isCrossRepository) == true ]]; then
		eject "$pr" "it comes from a fork. The queue runs a pull request's code with a token that can write to this repository, so a fork's pull request is merged by hand."
		return
	fi

	git fetch --quiet origin master "+refs/pull/$pr/head:refs/remotes/pull/$pr"
	head=$(git rev-parse "refs/remotes/pull/$pr")
	status "$head" pending "The checks run on its merge with master"
	testing=$head
	base=$(git rev-parse --short origin/master)
	git checkout --quiet --force --detach origin/master
	if ! git merge --quiet --no-ff --no-edit "$head"; then
		conflicts=$(git diff --name-only --diff-filter=U)
		git merge --abort
		eject "$pr" "it conflicts with master ($base) in:

\`\`\`
$conflicts
\`\`\`"
		return
	fi
	tested=$(git rev-parse 'HEAD^{tree}')

	log=$(mktemp)
	if ! { bash .github/scripts/rust-checks.sh && bash .github/scripts/host-checks.sh; } 2>&1 | tee "$log"; then
		eject "$pr" "the checks failed on its merge with master ($base). The end of their output:

\`\`\`
$(tail -n 60 "$log")
\`\`\`"
		return
	fi

	# Master's ruleset also wants the pull request's own run of the checks to have passed.
	if ! refused=$(gh pr checks "$pr" --required --watch --interval 15 2>&1) ||
		! refused=$(labeled_ready "$pr" 2>&1) ||
		! refused=$(gh pr merge "$pr" --merge --match-head-commit "$head" 2>&1); then
		eject "$pr" "the checks passed on its merge with master ($base), but it was not merged:

\`\`\`
$(tail -n 20 <<<"$refused")
\`\`\`"
		return
	fi
	merged=true
	status "$head" success "Merged"
	testing=

	git fetch --quiet origin master
	if [[ $(git rev-parse 'origin/master^{tree}') != "$tested" ]]; then
		echo "::error::master is not what was tested for #$pr: something else merged during the run"
		exit 1
	fi

	# GitHub deletes a merged branch only after a merge that a person made. Pull requests based on the
	# branch move to master first, as GitHub moves them when it deletes one: a pull request whose base
	# is deleted is closed.
	branch=$(gh pr view "$pr" --json headRefName --jq .headRefName)
	if [[ $(gh api "repos/$GITHUB_REPOSITORY/git/ref/heads/$branch" --jq .object.sha) == "$head" ]]; then
		stacked=$(gh api "repos/$GITHUB_REPOSITORY/pulls?state=open&base=$branch" --paginate --jq '.[].number')
		for based in $stacked; do
			gh pr edit "$based" --base master
		done
		gh api --method DELETE "repos/$GITHUB_REPOSITORY/git/refs/heads/$branch"
	fi

	# A merge made with a workflow's token leaves open the issues that the pull request closes.
	closes=$(gh pr view "$pr" --json closingIssuesReferences --jq ".closingIssuesReferences[]
		| select(.repository.owner.login + \"/\" + .repository.name == \"$GITHUB_REPOSITORY\") | .number")
	for issue in $closes; do
		gh issue close "$issue" || echo "::warning::#$pr merged, and #$issue, which it closes, is still open"
	done
}

stopped() {
	if [[ -n $testing ]]; then
		status "$testing" failure "The merge queue's run stopped before it was done with this"
	fi
	# A merge made with a workflow's token starts no workflow, so master's run is started here.
	if [[ $merged == true ]]; then
		gh workflow run ci.yml --ref master
	fi
}

main() {
	local pr
	trap stopped EXIT
	git config user.name merge-queue
	git config user.email merge-queue@users.noreply.github.com

	while true; do
		pr=$(next_ready)
		[[ -n $pr ]] || break
		echo "::group::#$pr"
		process "$pr"
		echo "::endgroup::"
	done
}

# The merges check out other versions of this file, and bash reads a script as it runs it. A
# function is read whole before it runs.
main
