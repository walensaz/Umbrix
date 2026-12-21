package umbrix.core.version

import java.util.Properties

/**
 * Single source of truth for the running Umbrix Workstation version and GitHub Releases endpoints.
 *
 * Resolves the build-time generated `umbrix-version.properties` resource first so both packaged
 * distributions and local Gradle dev runs report the exact same version as `build.gradle.kts`.
 */
object AppVersion {

  val RepoOwner: String = "walensaz"
  val RepoName: String = "Umbrix"
  val LatestReleaseApiUrl: String = s"https://api.github.com/repos/$RepoOwner/$RepoName/releases/latest"
  val ReleasesPageUrl: String = s"https://github.com/$RepoOwner/$RepoName/releases"

  private val FallbackVersion: String = "1.2.0"

  lazy val current: String = resolveVersion()

  private def resolveVersion(): String = {
    val fromResource = loadVersionFromProperties()
    fromResource
      .orElse(Option(getClass.getPackage).flatMap(pkg => Option(pkg.getImplementationVersion)))
      .map(_.trim)
      .filter(_.nonEmpty)
      .getOrElse(FallbackVersion)
  }

  private def loadVersionFromProperties(): Option[String] = {
    val stream = getClass.getResourceAsStream("/umbrix-version.properties")
    if (stream == null) {
      None
    } else {
      try {
        val properties = new Properties()
        properties.load(stream)
        Option(properties.getProperty("version")).map(_.trim).filter(_.nonEmpty)
      } catch {
        case _: Throwable => None
      } finally {
        try {
          stream.close()
        } catch {
          case _: Throwable => ()
        }
      }
    }
  }
}
