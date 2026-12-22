import zio.json.ast.Json
import zio.sbt.V
import zio.sbt.githubactions.{ActionRef, Condition, Step}

// Workflow steps for caching in CI that differ from the ones zio-sbt-ci provides
object CiSteps {

  private val onDefaultBranchPush =
    "github.event_name == 'push' && github.ref == format('refs/heads/{0}', github.event.repository.default_branch)"

  // Caches are only written by pushes to the default branch. Pull requests can read those, but caches they saved would
  // only be visible to themselves while still counting towards the repository's cache quota.
  private val cacheMode = s"$${{ ($onDefaultBranchPush) && 'write' || 'read' }}"

  // sbt/setup-sbt's own sbt disk cache uses one key for all jobs and is never updated once that key exists, so it is
  // replaced by the sbtDiskCache steps below
  val setupSbt: Step.SingleStep = Step.SingleStep(
    name = "Setup SBT",
    uses = Some(ActionRef(V("sbt/setup-sbt"))),
    parameters = Map("disk-cache" -> Json.Bool(false))
  )

  val cacheDependencies: Step.SingleStep = Step.SingleStep(
    name = "Cache Dependencies",
    uses = Some(ActionRef(V("coursier/cache-action"))),
    parameters = Map("cacheMode" -> Json.Str(cacheMode))
  )

  // Test of the disk cache mode proposed for sbt/setup-sbt
  def setupSbtWithDiskCache(job: String): Step.SingleStep = Step.SingleStep(
    name = "Setup SBT",
    uses = Some(ActionRef("mberndt123/setup-sbt@0e18e4a0276a948160a3d753f927de39287487f3")),
    parameters = Map(
      "disk-cache-mode" -> Json.Str("default-branch"),
      "disk-cache-key"  -> Json.Str(job)
    )
  )
}
