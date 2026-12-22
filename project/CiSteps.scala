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

  private val actionsCache = V("actions/cache")

  private def actionsCacheRef(action: String): ActionRef =
    ActionRef(actionsCache.replace("actions/cache@", s"actions/cache/$action@"))

  private val diskCachePath = "~/.cache/sbt"

  // Bump the version to start from empty caches
  private def diskCacheKeyPrefix(job: String) = s"sbt-disk-v1-$job-"

  /**
   * Steps around the build step of a job that keep sbt's disk cache (the
   * compiled classes, among others) between runs. There is one cache per job,
   * so that each holds what its job compiles. Pushes to the default branch
   * build from scratch and save a new cache: sbt never removes anything from
   * its disk cache, so restoring the previous one there would make the cache
   * grow with every push. All other runs restore the most recent cache of their
   * job. GitHub evicts the old caches.
   */
  def sbtDiskCache(job: String): (Seq[Step.SingleStep], Seq[Step.SingleStep]) = {
    val key    = diskCacheKeyPrefix(job) + "${{ github.sha }}"
    val before = Seq(
      Step.SingleStep(
        name = "Restore the sbt disk cache",
        uses = Some(actionsCacheRef("restore")),
        condition = Some(Condition.Expression(s"!($onDefaultBranchPush)")),
        parameters = Map(
          "path"         -> Json.Str(diskCachePath),
          "key"          -> Json.Str(key),
          "restore-keys" -> Json.Str(diskCacheKeyPrefix(job))
        )
      )
    )
    val after = Seq(
      Step.SingleStep(
        name = "Save the sbt disk cache",
        uses = Some(actionsCacheRef("save")),
        condition = Some(Condition.Expression(onDefaultBranchPush)),
        parameters = Map(
          "path" -> Json.Str(diskCachePath),
          "key"  -> Json.Str(key)
        )
      )
    )
    (before, after)
  }
}
