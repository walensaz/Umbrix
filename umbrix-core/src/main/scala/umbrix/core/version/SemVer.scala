package umbrix.core.version

/**
 * Lightweight, allocation-minimal semantic version representation (`major.minor.patch[-prerelease]`).
 *
 * Parses tags without `java.util.regex` to preserve Umbrix's linear-time, ReDoS-free invariants.
 */
final case class SemVer(
    major: Int,
    minor: Int,
    patch: Int,
    preRelease: String = ""
) extends Ordered[SemVer] {

  def isPreRelease: Boolean = preRelease.nonEmpty

  def formatted: String = {
    if (preRelease.isEmpty) {
      s"$major.$minor.$patch"
    } else {
      s"$major.$minor.$patch-$preRelease"
    }
  }

  def compare(that: SemVer): Int = {
    val majorCmp = Integer.compare(this.major, that.major)
    if (majorCmp != 0) {
      majorCmp
    } else {
      val minorCmp = Integer.compare(this.minor, that.minor)
      if (minorCmp != 0) {
        minorCmp
      } else {
        val patchCmp = Integer.compare(this.patch, that.patch)
        if (patchCmp != 0) {
          patchCmp
        } else if (this.preRelease.isEmpty && that.preRelease.isEmpty) {
          0
        } else if (this.preRelease.isEmpty) {
          1
        } else if (that.preRelease.isEmpty) {
          -1
        } else {
          this.preRelease.compareToIgnoreCase(that.preRelease)
        }
      }
    }
  }
}

object SemVer {

  /**
   * Parses a version string such as `"1.0.1"`, `"v1.1.0"`, or `"v1.2.0-rc.1"`.
   * Returns `None` if any numeric segment is missing, negative, or non-numeric.
   */
  def parse(rawVersion: String): Option[SemVer] = {
    if (rawVersion == null) {
      None
    } else {
      val trimmed = rawVersion.trim
      val withoutPrefix =
        if (trimmed.startsWith("v") || trimmed.startsWith("V")) trimmed.substring(1)
        else trimmed
      val plusIndex = withoutPrefix.indexOf('+')
      val withoutBuildMeta =
        if (plusIndex >= 0) withoutPrefix.substring(0, plusIndex)
        else withoutPrefix
      val dashIndex = withoutBuildMeta.indexOf('-')
      val (corePart, preReleasePart) =
        if (dashIndex >= 0) {
          (withoutBuildMeta.substring(0, dashIndex), withoutBuildMeta.substring(dashIndex + 1).trim)
        } else {
          (withoutBuildMeta, "")
        }

      val parts = corePart.split('.')
      if (parts.length < 2 || parts.length > 3) {
        None
      } else {
        val majorOpt = parseNonNegativeInt(parts(0))
        val minorOpt = parseNonNegativeInt(parts(1))
        val patchOpt = if (parts.length == 3) parseNonNegativeInt(parts(2)) else Some(0)
        (majorOpt, minorOpt, patchOpt) match {
          case (Some(major), Some(minor), Some(patch)) =>
            Some(SemVer(major, minor, patch, preReleasePart))
          case _ =>
            None
        }
      }
    }
  }

  /**
   * Returns true only when `candidateTag` is a valid non-prerelease version strictly newer than
   * `currentVersion`.
   */
  def isNewerStableRelease(candidateTag: String, currentVersion: String): Boolean = {
    (parse(candidateTag), parse(currentVersion)) match {
      case (Some(candidate), Some(current)) =>
        !candidate.isPreRelease && candidate.compare(current) > 0
      case _ =>
        false
    }
  }

  private def parseNonNegativeInt(segment: String): Option[Int] = {
    if (segment.isEmpty || !segment.forall(_.isDigit)) {
      None
    } else {
      scala.util.Try(segment.toInt).toOption.filter(_ >= 0)
    }
  }
}
