pipeline {
  agent any
  tools { jdk 'java21' }
  stages {
    stage('Backend') { steps { dir('backend') { sh 'sh ./mvnw clean verify' } } }
    stage('Frontend') { steps { dir('frontend') { sh 'npm install && npm run build' } } }
  }
}
