pipeline {
    agent any

    stages {
        stage('Unit Tests (Common & Android)') {
            steps {
                sh './gradlew --no-daemon :shared:testDebugUnitTest'
            }
        }
        stage('Assemble Android Debug APK') {
            steps {
                sh './gradlew --no-daemon :androidApp:assembleDebug'
            }
        }
    }

    post {
        always {
            junit allowEmptyResults: true, testResults: '**/test-results/**/*.xml'
        }
    }
}
