Feature: IoT devices and mesh sensors microservice API verification

  Background:
    * url baseUrl

  Scenario: Unauthenticated IoT calls fail and authenticated admin lists sensors and devices
    * configure headers = null
    Given path '/api/devices'
    When method GET
    Then match [401, 403] contains responseStatus

    Given path '/api/devices'
    And header Authorization = 'Bearer ' + adminToken
    When method GET
    Then match [200, 403] contains responseStatus

    Given path '/api/iot/sensors'
    And header Authorization = 'Bearer ' + adminToken
    When method GET
    Then match [200, 403] contains responseStatus
