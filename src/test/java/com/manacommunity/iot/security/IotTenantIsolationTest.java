package com.manacommunity.iot.security;

import com.manacommunity.common.model.Community;
import com.manacommunity.common.security.JwtTokenProvider;
import com.manacommunity.common.user.model.AppUser;
import com.manacommunity.common.user.repository.AppUserRepository;
import com.manacommunity.iot.client.repository.CommunityRepository;
import com.manacommunity.iot.devices.entity.SmartDevice;
import com.manacommunity.iot.devices.repository.SmartDeviceRepository;
import com.manacommunity.iot.mesh.entity.IoTSensor;
import com.manacommunity.iot.mesh.entity.SensorAnomalyEvent;
import com.manacommunity.iot.mesh.repository.IoTSensorRepository;
import com.manacommunity.iot.mesh.repository.SensorAnomalyEventRepository;
import com.manacommunity.iot.metering.MeteringEnums.MeterType;
import com.manacommunity.iot.metering.SmartMeter;
import com.manacommunity.iot.metering.SmartMeterRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sends real JWTs through the real security chain. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class IotTenantIsolationTest {

    @Autowired MockMvc mvc;
    @Autowired JwtTokenProvider tokens;
    @Autowired AppUserRepository users;
    @Autowired CommunityRepository communities;
    @Autowired IoTSensorRepository sensors;
    @Autowired SensorAnomalyEventRepository anomalies;
    @Autowired SmartDeviceRepository devices;
    @Autowired SmartMeterRepository meters;

    private Community own;
    private Community other;
    private String admin;
    private String resident;
    private String superAdmin;

    @BeforeEach
    void seed() {
        own = communities.save(Community.builder().name("Own").type("APARTMENT").active(true).build());
        other = communities.save(Community.builder().name("Other").type("APARTMENT").active(true).build());
        admin = token("admin", "ADMIN", null);
        resident = token("resident", "MEMBER", "101");
        superAdmin = token("super", "SUPER_ADMIN", null);
    }

    @Test
    void anonymousCallersAreRejectedEverywhere() throws Exception {
        for (String path : new String[]{"/api/iot/sensors", "/api/iot/anomalies", "/api/devices",
                "/api/v1/iot/metering/community/1", "/iot/meters/unit/A-101"}) {
            call(HttpMethod.GET, path, null, null, 401);
        }
        call(HttpMethod.POST, "/api/iot/emergency", null, "{\"message\":\"x\",\"severity\":\"HIGH\"}", 401);
        call(HttpMethod.POST, "/api/v1/iot/metering/billing/1/close-month?billingMonth=2026-12", null, null, 401);
        call(HttpMethod.GET, "/actuator/metrics", null, null, 401);
        call(HttpMethod.GET, "/iot/meters/unit/A-101", "not-a-jwt", null, 401);
    }

    @Test
    void refreshTokenIsNotAcceptedAsAccessToken() throws Exception {
        AppUser user = users.findByEmail("admin@iot.test").orElseThrow();
        call(HttpMethod.GET, "/api/iot/sensors", tokens.generateRefreshToken(user), null, 401);
    }

    @Test
    void adminCannotReachAnotherCommunity() throws Exception {
        Long sensor = sensor(other);
        Long device = device(other);
        SmartMeter meter = meter(other, "OTHER-1", "101", null);
        Long anomaly = anomaly(other, sensor);
        String reading = "{\"value\":5}";

        call(HttpMethod.GET, "/api/iot/sensors?communityId=" + other.getId(), admin, null, 403);
        call(HttpMethod.POST, "/api/iot/sensors", admin, sensorJson(other), 403);
        call(HttpMethod.PUT, "/api/iot/sensors/" + sensor, admin, sensorJson(own), 403);
        call(HttpMethod.POST, "/api/iot/sensors/" + sensor + "/reading", admin, reading, 403);
        call(HttpMethod.POST, "/api/iot/sensors/" + sensor + "/poll", admin, null, 403);
        call(HttpMethod.GET, "/api/iot/sensors/" + sensor + "/trend", admin, null, 403);
        call(HttpMethod.GET, "/api/iot/sensors/" + sensor + "/aggregates", admin, null, 403);
        call(HttpMethod.POST, "/api/iot/sensors/" + sensor + "/alert-configs", admin, "{\"alertType\":\"THRESHOLD_HIGH\"}", 403);
        call(HttpMethod.PUT, "/api/iot/anomalies/" + anomaly + "/resolve", admin, null, 403);
        call(HttpMethod.POST, "/api/iot/emergency?communityId=" + other.getId(), admin, "{\"message\":\"x\",\"severity\":\"HIGH\"}", 403);

        call(HttpMethod.GET, "/api/devices/" + device, admin, null, 403);
        call(HttpMethod.GET, "/api/devices/" + device + "/log", admin, null, 403);
        call(HttpMethod.POST, "/api/devices/" + device + "/heartbeat", admin, null, 403);
        call(HttpMethod.POST, "/api/devices/" + device + "/control", admin, "{\"action\":\"UNLOCK\",\"requestSource\":\"APP\"}", 403);
        call(HttpMethod.POST, "/api/devices/" + device + "/visitor-otp", admin, "{\"visitorName\":\"v\",\"validMinutes\":5}", 403);
        call(HttpMethod.POST, "/api/devices/" + device + "/verify-otp", admin, "{\"otp\":\"123456\"}", 403);

        call(HttpMethod.GET, "/api/v1/iot/metering/community/" + other.getId(), admin, null, 403);
        call(HttpMethod.GET, "/api/v1/iot/metering/readings/" + meter.getId(), admin, null, 403);
        call(HttpMethod.POST, "/api/v1/iot/metering/billing/" + meter.getId() + "/close-month?billingMonth=2026-12", admin, null, 403);
        call(HttpMethod.POST, "/api/v1/iot/metering/billing/cfbos-sync/" + other.getId() + "?billingMonth=2026-12", admin, null, 403);
        call(HttpMethod.POST, "/api/v1/iot/metering/telemetry/ingest", admin, telemetry("OTHER-1"), 403);

        assertThat(anomalies.findById(anomaly).orElseThrow().getResolvedAt()).isNull();
    }

    @Test
    void batchWithOneForeignMeterChangesNothing() throws Exception {
        SmartMeter mine = meter(own, "OWN-1", "101", null);
        meter(other, "OTHER-1", "101", null);
        String batch = "{\"readings\":[" + telemetry("OWN-1") + "," + telemetry("OTHER-1") + "]}";

        call(HttpMethod.POST, "/api/v1/iot/metering/telemetry/modbus-batch", admin, batch, 403);

        assertThat(meters.findById(mine.getId()).orElseThrow().getLastPulseCount()).isZero();
    }

    @Test
    void adminKeepsAccessToOwnCommunity() throws Exception {
        Long sensor = sensor(own);
        Long anomaly = anomaly(own, sensor);
        SmartMeter meter = meter(own, "OWN-1", "202", "B");

        call(HttpMethod.GET, "/api/iot/sensors", admin, null, 200);
        call(HttpMethod.POST, "/api/iot/sensors", admin, sensorJson(own), 200);
        call(HttpMethod.GET, "/api/devices/" + device(own), admin, null, 200);
        call(HttpMethod.GET, "/api/v1/iot/metering/readings/" + meter.getId(), admin, null, 200);
        call(HttpMethod.POST, "/api/v1/iot/metering/telemetry/ingest", admin, telemetry("OWN-1"), 200);

        // A client-supplied resolver is ignored; the audit trail records the caller.
        Long adminId = users.findByEmail("admin@iot.test").orElseThrow().getId();
        mvc.perform(build(HttpMethod.PUT, "/api/iot/anomalies/" + anomaly + "/resolve?resolvedBy=9999", admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resolvedBy").value(adminId));
    }

    @Test
    void residentSeesOnlyOwnUnitAndCannotManage() throws Exception {
        Long sensor = sensor(own);
        SmartMeter mine = meter(own, "OWN-1", "A-101", null);
        SmartMeter otherBlock = meter(own, "OWN-2", "101", "B");
        SmartMeter neighbour = meter(own, "OWN-3", "A-102", null);

        call(HttpMethod.GET, "/api/v1/iot/metering/readings/" + mine.getId(), resident, null, 200);
        call(HttpMethod.GET, "/api/v1/iot/metering/readings/" + otherBlock.getId(), resident, null, 403);
        call(HttpMethod.GET, "/api/v1/iot/metering/readings/" + neighbour.getId(), resident, null, 403);
        call(HttpMethod.GET, "/iot/meters/unit/A-101", resident, null, 200);
        call(HttpMethod.GET, "/iot/meters/unit/A-102", resident, null, 403);

        call(HttpMethod.GET, "/api/iot/sensors", resident, null, 200);
        call(HttpMethod.POST, "/api/iot/emergency", resident, "{\"message\":\"x\",\"severity\":\"HIGH\"}", 403);
        call(HttpMethod.POST, "/api/iot/sensors", resident, sensorJson(own), 403);
        call(HttpMethod.POST, "/api/iot/sensors/" + sensor + "/reading", resident, "{\"value\":5}", 403);
        call(HttpMethod.GET, "/api/v1/iot/metering/community/" + own.getId(), resident, null, 403);
        call(HttpMethod.POST, "/api/v1/iot/metering/telemetry/ingest", resident, telemetry("OWN-1"), 403);
        call(HttpMethod.POST, "/api/v1/iot/metering/billing/" + mine.getId() + "/close-month?billingMonth=2026-12", resident, null, 403);
    }

    @Test
    void superAdminMayNameAnyCommunity() throws Exception {
        call(HttpMethod.GET, "/api/iot/sensors?communityId=" + other.getId(), superAdmin, null, 200);
        call(HttpMethod.GET, "/api/v1/iot/metering/community/" + other.getId(), superAdmin, null, 200);
    }

    private void call(HttpMethod method, String path, String token, String body, int expected) throws Exception {
        int actual = mvc.perform(build(method, path, token, body)).andReturn().getResponse().getStatus();
        assertThat(actual).as(method + " " + path).isEqualTo(expected);
    }

    private MockHttpServletRequestBuilder build(HttpMethod method, String path, String token, String body) {
        MockHttpServletRequestBuilder builder = request(method, path);
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (body != null) builder.contentType(MediaType.APPLICATION_JSON).content(body);
        return builder;
    }

    private String token(String name, String role, String flat) {
        return tokens.generateToken(users.save(AppUser.builder()
                .email(name + "@iot.test").fullName(name).passwordHash("x").role(role)
                .isActive(true).gender("OTHER").phone("9" + Math.abs(name.hashCode())).dateOfBirth(java.time.LocalDate.of(1990, 1, 1)).block("A").flatNo(flat).community(own).build()));
    }

    private Long sensor(Community c) {
        return sensors.save(IoTSensor.builder().communityId(c.getId()).sensorName("s").sensorType("WATER_LEVEL")
                .location("roof").unit("L").pollingIntervalSeconds(300).build()).getId();
    }

    private Long anomaly(Community c, Long sensorId) {
        return anomalies.save(SensorAnomalyEvent.builder().sensorId(sensorId).communityId(c.getId())
                .eventType("THRESHOLD_HIGH").detectedValue(BigDecimal.TEN).severity("WARNING").description("d")
                .build()).getId();
    }

    private Long device(Community c) {
        return devices.save(SmartDevice.builder().communityId(c.getId()).deviceName("d").deviceType("DOOR_LOCK")
                .location("gate").accessibleBy("ALL_RESIDENTS").build()).getId();
    }

    private SmartMeter meter(Community c, String serial, String unit, String block) {
        return meters.save(SmartMeter.builder().meterSerialNumber(serial).meterType(MeterType.ELECTRICITY_METER)
                .community(c).unitNumber(unit).blockName(block).build());
    }

    private static String sensorJson(Community c) {
        return "{\"communityId\":" + c.getId() + ",\"sensorName\":\"n\",\"sensorType\":\"WATER_LEVEL\",\"location\":\"roof\",\"unit\":\"L\"}";
    }

    private static String telemetry(String serial) {
        return "{\"meterSerialNumber\":\"" + serial + "\",\"pulseCount\":5}";
    }
}
