@regression @updateMyData
Feature: Update My Data

  Background:
    Given the user is logged in with their VID

  @smoke
  Scenario: Update name details
    When the user navigates to Update My Data
    And the user updates their name details
    Then the data update should be confirmed

  Scenario: Update address details
    When the user navigates to Update My Data
    And the user updates their address details
    Then the data update should be confirmed

  Scenario: Update preferred language
    When the user navigates to Update My Data
    And the user updates their preferred language
    Then the data update should be confirmed

  # Cancellation coverage is inlined here so it reuses this scenario's own in-progress draft
  # and does not submit an extra update that blocks later @updateMyData scenarios.
  Scenario: Update email address via OTP
    When the user navigates to Update My Data
    And the user updates their email address
    Then the data update should be confirmed
    When the user navigates to Update My Data
    And the user attempts to update their address details while a request is in progress
    Then the existing request cancellation popup should be displayed
