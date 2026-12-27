@Library('nstut-ci') _
def matrix
if (env.JOB_NAME != 'UpperMoon0-main/Economy-Bounties/main' || env.CHANGE_ID || env.BRANCH_NAME != 'main') {
    error('Canonical Economy Bounties main only')
}
node('ci-role-general && ci-os-linux && ci-elastic-native-gradle') {
    nstutNativeAdmission()
    deleteDir()
    String revision = '425279cb41b0e6b41f582d7c40e0f6427b96ec90'
    def control = checkout([$class: 'GitSCM', branches: [[name: revision]],
        userRemoteConfigs: [[url: 'ssh://git@ssh.github.com:443/UpperMoon0/NsTut-CICD.git',
            credentialsId: 'readonly-central-ci-library']]])
    if (control.GIT_COMMIT != revision) { error('Unexpected control revision') }
    sh 'git merge-base --is-ancestor HEAD refs/remotes/origin/main'
    stash name: 'control', includes: 'jenkins/minecraft-mods/economy-bounties/*.py,jenkins/minecraft-mods/economy-bounties/economy.lock.json,jenkins/library/resources/openui/public_openui_maven.py'
    matrix = load 'jenkins/minecraft-mods/economy-bounties/matrix.groovy'
}
matrix.runMatrix(false, scm)
