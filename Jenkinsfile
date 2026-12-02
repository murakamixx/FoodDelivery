pipeline {
    agent any

    options {
        skipDefaultCheckout(true)
        disableConcurrentBuilds()
    }

    triggers {
        pollSCM('* * * * *')
    }

    environment {
        JAVA_HOME = 'C:\\Program Files\\Java\\jdk-21.0.12'
        PATH = "${JAVA_HOME}\\bin;${env.PATH}"
    }

    parameters {
        string(
            name: 'DELIVERY_CITY',
            defaultValue: 'Moscow',
            description: 'Город доставки'
        )
        choice(name: 'ENVIRONMENT', choices: ['dev', 'test'], description: 'Application configuration')
        booleanParam(name: 'FAIL_TEST_DEMO', defaultValue: false, description: 'Fail one JUnit test before deploy')
        booleanParam(name: 'FAIL_STARTUP_DEMO', defaultValue: false, description: 'Verify rollback after a startup error')
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                bat '@git rev-parse HEAD'
            }
        }

        stage('Build') {
            steps {
                bat 'mvn -B clean compile'
            }
        }

        stage('Static Analysis') {
            steps {
                bat 'mvn -B checkstyle:check'
            }
        }

        stage('Test') {
            steps {
                echo "Город доставки: ${params.DELIVERY_CITY}"
                script {
                    bat "mvn -B test -Dlab.fail.test=${params.FAIL_TEST_DEMO == true}"
                }
            }
        }

        stage('Package') {
            steps {
                bat 'mvn -B package -DskipTests'
            }
        }

        stage('Configuration Check') {
            steps {
                script {
                    String selected = params.ENVIRONMENT ?: 'dev'
                    if (!(selected in ['dev', 'test'])) {
                        error 'Unsupported ENVIRONMENT. Use dev or test.'
                    }
                    env.LAB_ENV = selected
                }
                bat '''@echo off
java "-Dapp.config=config/%LAB_ENV%.properties" -jar target/application.jar --check-config %LAB_ENV%
'''
                withCredentials([string(credentialsId: 'food-delivery-admin-promo', variable: 'ADMIN_PROMO_TOKEN')]) {
                    bat '''@echo off
java "-Dapp.config=config/%LAB_ENV%.properties" -jar target/application.jar --admin-promo %LAB_ENV%
'''
                }
            }
        }

        stage('Deploy') {
            steps {
                script {
                    env.LAB_DEPLOY_STARTED = 'true'
                }
                bat '''@echo off
powershell.exe -NoProfile -NonInteractive -File scripts/Deploy.ps1 -Action Deploy -DeployDir "%WORKSPACE%@deploy"
'''
            }
        }

        stage('Run and Verify') {
            steps {
                script {
                    String startupFlag = params.FAIL_STARTUP_DEMO == true ? ' -SimulateStartupFailure' : ''
                    bat """@echo off
powershell.exe -NoProfile -NonInteractive -File scripts/Deploy.ps1 -Action Verify -DeployDir "%WORKSPACE%@deploy" -Environment %LAB_ENV%${startupFlag}
"""
                }
            }
        }
    }

    post {
        unsuccessful {
            script {
                if (env.LAB_DEPLOY_STARTED == 'true') {
                    bat '''@echo off
powershell.exe -NoProfile -NonInteractive -File scripts/Deploy.ps1 -Action Rollback -DeployDir "%WORKSPACE%@deploy"
'''
                }
            }
        }
        always {
            junit(
                testResults: 'target/surefire-reports/*.xml',
                allowEmptyResults: true
            )
            archiveArtifacts(
                artifacts: 'target/checkstyle-result.xml, target/logs/*.log, target/application.jar',
                fingerprint: true,
                allowEmptyArchive: true
            )
        }
    }
}
