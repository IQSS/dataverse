# Making Releases

```{contents}
:local:
```

## Introduction

```{note}
This document is about releasing the main Dataverse app (<https://github.com/IQSS/dataverse>). See {doc}`making-library-releases` for how to release our various libraries. Other projects have their own release documentation, such as the [Dataverse frontend](https://github.com/IQSS/dataverse-frontend/blob/develop/docs/making-releases.md).
```

```{note}
Below you'll see branches like "develop" and "master" mentioned. For more on our branching strategy, see {doc}`version-control`.
```

Dataverse releases are time-based as opposed to being feature-based. That is, we announce an approximate release date in advance (e.g. for [6.8](https://groups.google.com/g/dataverse-community/c/Y0G9mw4raLU/m/om8vjjVAAQAJ)) and try to hit that deadline. If features we're working on aren't ready yet, the train will leave the station without them. We release quarterly.

Occasionally, we make unplanned releases when something can't wait for the next scheduled release, such as a fix for a security issue or a serious bug. These are usually hotfix releases (see below).

We also announce "last call" dates for both community pull requests and those made by core developers. If you are part of the community and have made a pull request, you have until this date to ask the team to add the upcoming milestone to your pull request. The same goes for core developers. This is not a guarantee that these pull requests will be reviewed, tested, QA'ed and merged before {ref}`code freeze <declare-code-freeze>`, but we'll try.

## Regular or Hotfix?

Early on, make sure it's clear what type of release this is. The steps below describe making both regular releases and hotfix releases.

- regular

  - e.g. 6.5 (minor)
  - e.g. 7.0 (major)

- hotfix

  - e.g. 6.4.1 (patch)
  - e.g. 7.0.1 (patch)

## Ensure Issues Have Been Created

We have a "create release issues" script at <https://github.com/IQSS/dataverse-pm> that should be run a week or so before code freeze.

A parent issue is created (see the [6.12 example](https://github.com/IQSS/dataverse-pm/issues/574)) and a number of sub-issues.

For each issue that is created by the script there is likely a corresponding step in this document that has "dedicated" label on it like this:

<span class="label label-success pull-left">Dedicated Issue</span>&nbsp;

There are a variety of reasons why a step might deserve its own dedicated issue:

- The step can be done by a team member other than the person doing the release.
- Stakeholders might be interested in the status of a step (e.g. has the release been deployed to the demo site).

Steps don't get their own dedicated issue if it would be confusing to have multiple people involved. Too many cooks in the kitchen, as they say. Also, some steps are so small the overhead of an issue isn't worth it.

## Announce the Timeline for the Next Release

<span class="label label-success pull-left">Dedicated Issue</span>&nbsp;

For the next release in our list of [milestones](https://github.com/IQSS/dataverse/milestones), pass the release date to {download}`generate_release_dates.py <../../../../scripts/dev/release-dates/generate_release_dates.py>`. Put these dates on the milestone and accounce them. See examples from the [Google Group](https://groups.google.com/g/dataverse-community/c/kKh4YUBzU9I/m/7wF1048PCgAJ) and [Zulip](https://dataverse.zulipchat.com/#narrow/channel/375707-community/topic/Release.206.2E12.20Timeline/near/615705804).

## Check If Payara, Solr, or PostgreSQL Should Be Updated

Some upgrades are easy. Others require significant code changes, especially for Payara and Solr. Try to strike a balance between giving the team enough time to make code changes and being up-to-date with the latest release.

Check <https://github.com/payara/Payara/releases> to see if there has been a new Payara release. If so, for any security vulnerabilities, try to figure out (with the team's help) if they are serious enough that we should update Payara as part of the release. If so, create an issue, give it the next milestone, and put it in "ready for triage" so the team can size it.

Do the same for Solr by checking <https://solr.apache.org/downloads.html>. That page also shows when versions go EOL, which is good to check.

For PostgreSQL, sysadmins running Dataverse are usually not prevented from upgrading to the latest minor PostgreSQL version. Often, they receive updates through a Linux package manager. That said, it's good to check <https://www.postgresql.org/support/versioning/> from time to time to see when the major version is going EOL.

## Push Back Milestones on Pull Requests and Issues That Missed the Train

As the code freeze date approaches, work with the team to decide which pull requests won't make the cut, and bump them to the next release. Don't worry. There will be [another train](https://github.com/IQSS/dataverse/milestones). 🚂

```{note}
When you bump a pull request to the next milestone, bump the issues it closes at the same time. A pull request and its issues should always have the same milestone.
```

(declare-code-freeze)=
## Declare a Code Freeze

The code freeze date is announced well in advance.

When we declare a code freeze, we mean:

- No additional features will be merged until the freeze is lifted.
- Bug fixes will only be merged if they relate to the upcoming release in some way, such as fixes for regressions or performance problems in that release.
- Pull requests that directly affect the release, such as bumping the version, will be merged, of course.

The benefits of the code freeze are:

- The team can focus on getting the release out together.
- Regression and performance testing can happen on code that isn't changing.
- The release notes can be written without having to worry about new features (and their release note snippets) being merged in.

In short, the steps described below become easier under a code freeze.

(write-release-notes)=
## Write Release Notes

<span class="label label-success pull-left">Dedicated Issue</span>&nbsp;

Developers express the need for an addition to release notes by creating a "release note snippet" in `/doc/release-notes` containing the name of the issue they're working on. The name of the branch could be used for the filename with ".md" appended (release notes are written in Markdown) such as `5053-apis-custom-homepage.md`. See {ref}`writing-release-note-snippets` for how this is described for contributors.

The task at or near release time is to collect these snippets into a single file.

- Find the issue in GitHub that tracks the work of creating release notes for the upcoming release.
- Create a branch, add a .md file for the release (ex. 6.10.1 Release Notes) in `/doc/release-notes` and write the release notes, making sure to pull content from the release note snippets mentioned above.
- We don't want readers to reach a dead end. Don't just write, "This or that bug was fixed." Always include at least the pull request number so that the reader can click something to learn more. Write somethine like "This or that bug was fixed. See #1234." For features, include a link to the guides as well.
- Delete (`git rm`) the release note snippets as the content is added to the main release notes file.
- Include instructions describing the steps required to upgrade the application from the previous version. These must be customized for release numbers and special circumstances such as changes to metadata blocks and infrastructure. These instructions are required for the next steps (deploying to various environments) so try to prioritize them over finding just the right words in release highlights (which you can do later).
- We usually include a "Security Updates" section due to dependencies we've updated. Under that section, give credit to any security researchers who have reported vulnerabilities. In the [6.11 release notes](https://github.com/IQSS/dataverse/releases/tag/v6.11), for example, we wrote "We would like to thank [person1], [person2], and [person3] for notifying us about vulnerabilities that were fixed in this release." See {ref}`security-researcher-credit` and {ref}`reporting-security-issues`.
- Make a pull request. Here's an example: <https://github.com/IQSS/dataverse/pull/12671>
- Note that we won't merge the release notes until after we have confirmed that the upgrade instructions are valid by performing a couple upgrades.

For a hotfix, don't write the release notes in a separate branch. Instead, write them in the release branch (see {ref}`prepare-release-branch` below), right after bumping the version numbers. Otherwise, follow the guidance above, including collecting any release note snippets and writing upgrade instructions.

## Build Release Candidate

<span class="label label-success pull-left">Dedicated Issue</span>&nbsp;

Go to <https://github.com/IQSS/dataverse/actions/workflows/generate_war_file.yml> click "run workflow". For a regular release, make sure the branch is "develop". For a hotfix, you will use whatever branch name is used for the hotfix. Leave the custom label blank and click "run workflow". This will create an action that should result in a zip file. Inside that zip is another zip that contains the war file.

## Deploy Release Candidate to Internal

<span class="label label-success pull-left">Dedicated Issue</span>&nbsp;

ssh into the dataverse-internal server and download the release candidate war file you built above.

Go to /doc/release-notes, open the release-notes.md file for the release we're working on, and perform all the steps under "Upgrade Instructions". Note that for regular releases, we haven't bumped the version yet so you won't be able to follow the steps exactly. (For hotfix releases, the version will be bumped already.)

## Deploy Release Candidate to QA

<span class="label label-success pull-left">Dedicated Issue</span>&nbsp;

Deploy the same war file to <https://qa.dataverse.org> using the same upgrade instructions as above.

## Solicit Feedback from Curation Team

Ask the curation team to test on <https://qa.dataverse.org> and give them five days to provide feedback. This is our main form of regression testing for the UI.

## Conduct Performance Testing

<span class="label label-success pull-left">Dedicated Issue</span>&nbsp;

See {ref}`locust` and <https://github.com/IQSS/dataverse/issues/12284>, for example.

## Build the Guides for the Release Candidate

Jenkins has been turned off. For the short-term, throw something at Don, who can build/push updated guides to guides.dataverse.org.

- Repository URL: `https://github.com/IQSS/dataverse.git`
- Branch Specifier (blank for 'any'): `*/develop`

Make sure the guides directory appears in the expected location such as <https://guides.dataverse.org/en/6.8-rc.1/>

## Deploy Release Candidate to Demo

<span class="label label-success pull-left">Dedicated Issue</span>&nbsp;

Time has passed. The curation team has given feedback. Fixes may have been merged into the "develop" branch. We're ready to actually make the release now, which includes deploying a release candidate to the demo server.

Build a new war file, if necessary, and deploy it to <https://demo.dataverse.org> using the upgrade instructions in the release notes.

## Merge Release Notes (Once Ready)

If the upgrade instructions are perfect, simply merge the release notes.

If the upgrade instructions aren't quite right, work with the authors of the release notes until they are good enough, and then merge.

For a hotfix, there are no release notes to merge yet. They will be merged along with the release branch.

(prepare-release-branch)=
## Prepare Release Branch

<span class="label label-success pull-left">Dedicated Issue</span>&nbsp;

**Note:** The changes below must be the very last commits merged into the develop branch before it is merged into master and tagged for the release!

For a regular release, branch from the "develop" branch and give the branch a name like "12520-bump-to-6.12" like we did at <https://github.com/IQSS/dataverse/pull/12710>.

For a hotfix release, branch from the appropriate tag such as `v6.12` and give the branch a reasonable name. We will be making the pull request against the "master" branch.

Make the following changes in the release branch.

Increment the version number to the milestone (e.g. 6.12) in the following two files:

- modules/dataverse-parent/pom.xml -> `<properties>` -> `<revision>`
- doc/sphinx-guides/source/conf.py

In the following `versions.rst` file:

- doc/sphinx-guides/source/versions.rst - Below the `- |version|` bullet (`|version|` comes from the `conf.py` file you just edited), add a bullet for what is soon to be the previous release.

If you are making a regular release, return to the parent pom and make the following change, which is necessary for proper tagging of images:

- modules/dataverse-parent/pom.xml -> `<profiles>` -> profile "ct" -> `<properties>` -> Set `<base.image.version>` to `${revision}`

(Before you make this change the value should be `${parsedVersion.majorVersion}.${parsedVersion.nextMinorVersion}`. Later on, after cutting a release, we'll change it back to that value. See {ref}`base_image_post_release`.)

Test the changes in Docker. Note that you will have to build the base image manually. See {ref}`base-image-build-instructions`.

If you are making a regular release, you can refer to <https://github.com/IQSS/dataverse/pull/12710> as an example of the changes described above. Make a pull request. Make sure tests are passing. Have someone approve it. Once we have collectively decided to go forward with the release, merge the pull request and delete the branch.

If you are making a hotfix release, `<base.image.version>` should already be set to `${revision}`. If so, leave it alone. Go ahead and do the normal bumping of version numbers described above. Write release notes. Make the pull request against the "master" branch. Put it through review and QA, including merging. After merging, delete the branch. Later we'll pick up the hotfix in "develop" by merging "master" into it. More on this later.

## Merge "develop" into "master" (non-hotfix only)

If this is a regular (non-hotfix) release, create a pull request to merge the "develop" branch into the "master" branch using this "compare" link: <https://github.com/IQSS/dataverse/compare/master...develop>

After making the pull request, allow time for important tests pass:

- Unit tests: Maven Tests
- API tests: "Dataverse API Tests" job of the Dataverse Tests workflow, which runs as part of Maven Tests
- JSF tests: "Dataverse JSF Tests" jobs (one per browser) of the Dataverse Tests workflow, which runs as part of Maven Tests

Don't worry about style and quality test failures such as these:

- Code scanning results / CodeQL
- Maven CheckStyle Task / Checkstyle job
- Maven Tests / SonarQube Analysis and Coverage

It's ok to skip code review.

After merging, do **not** delete the "develop" branch, even though GitHub offers a "Delete branch" button.

When merging the pull request, be sure to choose "create a merge commit" and not "squash and merge" or "rebase and merge". We suspect that choosing squash or rebase may have led to [lots of merge conflicts](https://github.com/IQSS/dataverse/pull/11647#issuecomment-3085289132) when we tried to perform this "merge develop to master" step, forcing us to [re-do](https://docs.google.com/document/d/1oit6LLDUWpNpV_uWveOMvdwDsaUey-74ehvzCZp1f3k/edit?usp=sharing) the previous release before we could proceed with the current release.

If this is a hotfix release, skip this whole "merge develop to master" step (the "develop" branch is not involved until later).

## Confirm "master" Mergeability

Hopefully, the previous step went ok. As a sanity check, use the "compare" link at <https://github.com/IQSS/dataverse/compare/master...develop> again to look for merge conflicts without making a pull request.

If the GitHub UI tells you there would be merge conflicts, something has gone horribly wrong (again) with the "merge develop to master" step. Stop and ask for help.

## Add Milestone to Pull Requests and Issues

Often someone is making sure that the proper milestone (e.g. 6.10.1) is being applied to pull requests and issues, but sometimes this falls between the cracks.

Check for merged pull requests that have no milestone by going to <https://github.com/IQSS/dataverse/pulls> and entering [is:pr is:merged no:milestone](https://github.com/IQSS/dataverse/pulls?q=is%3Apr+is%3Amerged+no%3Amilestone) as a query. If you find any, first check if those pull requests are against open pull requests. If so, do nothing. Otherwise, add the milestone to the pull request and any issues it closes. This includes the "merge develop into master" pull request above.

Also check that the issues closed by each pull request in the milestone have the same milestone as the pull request. Issues should be bumped together with their pull request, but they sometimes get left behind.

(build-guides)=
## Build the Guides for the Release

Jenkins has been turned off. For the short-term, throw something at Don, who can build/push updated guides to guides.dataverse.org.

- Repository URL: `https://github.com/IQSS/dataverse.git`
- Branch Specifier (blank for 'any'): `*/master`

Make sure the guides directory appears in the expected location such as <https://guides.dataverse.org/en/6.10.1/>

(run-build-create-war)=
## Run a Build to Create the War File

Go to <https://github.com/IQSS/dataverse/actions/workflows/generate_war_file.yml> click "run workflow". Change the branch to "master". Leave the custom label blank and click "run workflow". This will create an action that should result in a zip file. Inside that zip is another zip that contains the war file. Download it.

The build number will appear in `/api/info/version` (along with the commit mentioned above) from a running installation (e.g. `{"version":"6.10.1","build":"master-300d5b5"}`).

## Deploy Final Release on Demo

<span class="label label-success pull-left">Dedicated Issue</span>&nbsp;

Do this immediately after building the war file above. You already did the hard work of deploying a release candidate to <https://demo.dataverse.org>. It should be relatively straightforward to undeploy the release candidate and deploy the final release.

## Build Installer (dvinstall-VERSION.zip)

In a git checkout of the source, switch to the master branch and pull the latest.

Unzip the zip file from the previous step.

Copy the war file to the `target` directory in the root of the repo (create the `target` directory, if necessary):

```bash
cp ~/Downloads/built-app.zip .
unzip built-app.zip
rm built-app.zip
mkdir -p target
mv dataverse-*.war target
```

Then, create the installer:

```bash
cd scripts/installer
make clean
make
```

A zip file named after the release version, such as `dvinstall-6.12.1.zip`, should be produced. The version number is taken from `modules/dataverse-parent/pom.xml`. The war file inside the installer keeps its versioned name (e.g. `dataverse-6.12.1.war`), so new installations deploy the application as `dataverse-VERSION`, the same name used for upgrades.

## Create a Draft Release on GitHub

Go to <https://github.com/IQSS/dataverse/releases/new> to start creating a draft release.

- Under "Select tag" you will be creating a new tag. Have it start with a "v" such as `v6.10.1`. Click "Create new tag". Don't worry, the tag won't be created until you publish.
- Under "Target", choose "master". This commit will appear in `/api/info/version` from a running installation.
- Under "Release title" use the same name as the tag such as `v6.10.1`.
- In the description, copy and paste the content from the release notes .md file created in the "Write Release Notes" steps above.
- Under "attach binaries", upload the war file and installer you created above.
- Click "Save draft" because we do not want to publish the release yet.

At this point you can send around the draft release for any final feedback. Links to the guides for this release should be working now, since you build them above.

Make corrections to the draft, if necessary. It will be out of sync with the .md file, but that's ok ([#7988](https://github.com/IQSS/dataverse/issues/7988) is tracking this).

## Publish the Release

Click the "Publish release" button.

## Update Guides Link

"latest" at <https://guides.dataverse.org/en/latest/> is a symlink to the directory with the latest release.

ssh into the guides server and update the symlink to point to the latest release, as in the example below.

```bash
cd /var/www/html/en
ln -s 6.10.1 latest
```

This step could be done before publishing the release if you'd like to double check that links in the release notes work.

## Test Docker Images

Publishing the release should have trigged the ["Container Images Scheduled Maintenance" GitHub Action](https://github.com/IQSS/dataverse/actions/workflows/container_maintenance.yml). Allow it to finish and then go to <https://hub.docker.com/u/gdcc> and navigate to "gdcc/dataverse".

Click on "tags" and look at the "latest" tag. Was it just updated? Good! If not, we plan to address this is <https://github.com/IQSS/dataverse/issues/12514> but for now, as a workaround, run the action again. Go to <https://github.com/IQSS/dataverse/actions/workflows/container_maintenance.yml> and click the "run workflow" dropdown. Make sure the branch is set to "develop" and click "run workflow" button.

Wait for the action to finish and then check again that the "latest" tag has been updated.

Locally, delete old images and spin up the "latest" tag.

```bash
docker rmi gdcc/dataverse:latest
docker rmi gdcc/configbaker:latest
cd docker/compose/demo
rm -rf data
docker compose up
```

Wait for the bootstrapping process to complete. Then, look at <http://localhost:8080/api/info/version> to make sure "version" shows the version that you just released. Note that it's normal for "build" to be null for our Docker images.

## Close Milestone on GitHub

Now that we've published the release, close the [milestone](https://github.com/IQSS/dataverse/milestones).

(base_image_post_release)=
## Update the Container Base Image Version Property

<span class="label label-success pull-left">Dedicated Issue</span>&nbsp;

Create a new branch (any name is fine but `prepare-next-iteration` is suggested) and update the following files to prepare for the next development cycle:

- modules/dataverse-parent/pom.xml -> `<profiles>` -> profile "ct" -> `<properties>` -> Set `<base.image.version>` to `${parsedVersion.majorVersion}.${parsedVersion.nextMinorVersion}`

Create a pull request.

Wait for checks to complete. The new base image hasn't been published yet, but the "Dataverse Tests" workflow builds the base image from the pull request itself, so its checks should pass.

Put the pull request through code review, like usual.

Give it a milestone of the next release, the one **after** the one we're working on. Once the pull request has been approved, merge it and delete the branch. It should be the first PR merged of the next release.

For more background, see {ref}`base-image-supported-tags`. For an example, see <https://github.com/IQSS/dataverse/pull/10896>

For a hotfix, we will do this later and in a different branch. See below.

(update-schemaspy)=
## Update SchemaSpy

We maintain SchemaSpy at URLs like <https://guides.dataverse.org/en/latest/schemaspy/index.html> and (for example) <https://guides.dataverse.org/en/6.6/schemaspy/index.html>

To get it, download the `schemaspy-<version>` artifact from the latest [Dataverse Tests](https://github.com/IQSS/dataverse/actions/workflows/dataverse_tests.yml) run on the release branch.

Then get the attention of the core team and ask someone to put it on the guides server for the new release.

Consider updating [the thread](https://groups.google.com/g/dataverse-community/c/f95DQU-wlVM/m/cvUp3E9OBgAJ) on the mailing list once the update is in place.

See also {ref}`schemaspy`.

## Add the Release to the Dataverse Roadmap

```{note}
This step is currently a no-op. We're keeping it here in case the roadmap starts listing releases.
```

If <https://www.iq.harvard.edu/roadmap-dataverse-project> shows a list of releases, add it there.

## Announce the Release

<span class="label label-success pull-left">Dedicated Issue</span>&nbsp;

- Make a blog post at <https://dataverse.org/blog>
- Post a message at <https://groups.google.com/g/dataverse-community>
- Post a message under #community at <https://dataverse.zulipchat.com>

## For Hotfixes, Merge "master" into "develop"

Note: this only applies to hotfixes!

We've merged the hotfix into the "master" branch but now we need the fixes (and version bump) in the "develop" branch.

Make a new branch off the "master" branch. You can call it something like "6.7.1-merge-to-develop".

```
git checkout master
git pull
git checkout -b 6.7.1-merge-to-develop
```

In that branch, do the {ref}`base_image_post_release` step you skipped above. Now is the time.

Create a pull request against "develop". Merge conflicts are possible and this pull request should go through review and QA like normal. For an example, see <https://github.com/IQSS/dataverse/pull/13049>. After it has been merged, delete the branch.

## For Hotfixes, Tell Developers to Merge "develop" into Their Branches and Rename SQL Scripts

Note: this only applies to hotfixes!

Because we have merged a version bump from the hotfix into the "develop" branch, any SQL scripts in the "develop" branch should be renamed (from "5.11.0" to "5.11.1" for example). (To read more about our naming conventions for SQL scripts, see {doc}`sql-upgrade-scripts`.)

Look at `src/main/resources/db/migration` in the "develop" branch and if any SQL scripts have the wrong version, make a pull request (or ask a developer to) to update them (all at once in a single PR is fine).

Tell developers to merge the "develop" into their open pull requests (to pick up the new version and any fixes) and rename SQL scripts (if any) with the new version.

## Alert Translators About the New Release

Create an issue at <https://github.com/GlobalDataverseCommunityConsortium/dataverse-language-packs/issues> to say a new release is out and that we would love for the properties files for English to be added.

For example, for 6.11 we wrote "Update en_US/Bundle.properties etc. for Dataverse 6.11" at <https://github.com/GlobalDataverseCommunityConsortium/dataverse-language-packs/issues/139>

## Lift the Code Freeze and Encourage Developers to Update Their Branches

First, double check that the pull request that contains the change in the {ref}`base_image_post_release` step has been merged.

It's now safe to lift the code freeze. We can start merging pull requests into the "develop" branch for the next release.

Let developers know that they should merge the latest from the "develop" branch into any branches they are working on. (For hotfixes we've already told them this.)
