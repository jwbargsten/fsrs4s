val scalacVersion = "3.3.9"
val vCats = "2.13.0"

ThisBuild / organization := "org.bargsten"
ThisBuild / organizationName := "Joachim Bargsten"

ThisBuild / version := "0.4.0"

lazy val root = project
  .in(file("."))
  .aggregate(core)
  .settings(
    scalaVersion := scalacVersion,
    publish / skip := true,
    sonaDeploymentName := (core / sonaDeploymentName).value
  )

lazy val core = project
  .in(file("core"))
  .settings(
    name := "fsrs4s",
    scalaVersion := scalacVersion,
    libraryDependencies ++= Seq(
      "org.typelevel" %% "cats-core" % vCats,
      "org.scalatest" %% "scalatest" % "3.2.20" % "test",
    )
  )

ThisBuild / organizationHomepage := Some(url("https://bargsten.org/"))

ThisBuild / scmInfo := Some(
  ScmInfo(
    url("https://github.com/jwbargsten/fsrs4s"),
    "scm:git@github.com:jwbargsten/fsrs4s.git"
  )
)
ThisBuild / developers := List(
  Developer(
    id = "jwbargsten",
    name = "Joachim Bargsten",
    email = "jw@bargsten.org",
    url = url("https://bargsten.org")
  )
)

ThisBuild / versionScheme := Some("early-semver")

Global / pgpSigningKey := sys.env.get("PGP_KEY_ID")

ThisBuild / description := "fsrs implementation for Scala 3"
ThisBuild / licenses := List(
  "Apache 2" -> new URI("http://www.apache.org/licenses-2.0.txt").toURL
)
ThisBuild / homepage := Some(url("https://github.com/jwbargsten/fsrs4s"))

ThisBuild / pomIncludeRepository := { _ => false }
ThisBuild / publishMavenStyle := true

ThisBuild / publishTo := {
  val centralSnapshots = "https://central.sonatype.com/repository/maven-snapshots/"
  if (isSnapshot.value) Some("central-snapshots" at centralSnapshots)
  else localStaging.value
}
