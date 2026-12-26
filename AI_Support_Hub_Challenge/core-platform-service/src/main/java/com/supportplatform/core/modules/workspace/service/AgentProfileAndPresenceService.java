package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentRosterItemDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentSkillDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.UpdateAgentProfileRequest;
import com.supportplatform.core.modules.workspace.entity.AgentAvailabilityEntity;
import com.supportplatform.core.modules.workspace.entity.AgentPresenceEntity;
import com.supportplatform.core.modules.workspace.entity.AgentProfileEntity;
import com.supportplatform.core.modules.workspace.entity.AgentSkillEntity;
import com.supportplatform.core.modules.workspace.entity.AgentWorkloadEntity;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.repository.AgentAvailabilityRepository;
import com.supportplatform.core.modules.workspace.repository.AgentPresenceRepository;
import com.supportplatform.core.modules.workspace.repository.AgentProfileRepository;
import com.supportplatform.core.modules.workspace.repository.AgentSkillRepository;
import com.supportplatform.core.modules.workspace.repository.AgentWorkloadRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Manages human support agent routing profiles, availability states,
 * skills, working-hour shifts, live presence heartbeats, and workload records.
 */
@Service
@RequiredArgsConstructor
public class AgentProfileAndPresenceService {

    public static final Set<String> SUPPORT_ROLES = Set.of(
            "SUPPORT_AGENT", "SUPERVISOR", "SUPPORT_MANAGER", "ORG_ADMIN");
    public static final Set<String> VALID_AVAILABILITY_STATES = Set.of(
            "AVAILABLE", "BUSY", "AWAY", "OFFLINE");

    private final TenantUserRepository userRepository;
    private final AgentProfileRepository profileRepository;
    private final AgentAvailabilityRepository availabilityRepository;
    private final AgentSkillRepository skillRepository;
    private final AgentWorkloadRepository workloadRepository;
    private final AgentPresenceRepository presenceRepository;

    @Transactional
    public List<AgentRosterItemDto> listAgentRoster() {
        List<TenantUserEntity> staff = userRepository.findByStatusAndRoleCodeInOrderByFullNameAsc(
                "ACTIVE", SUPPORT_ROLES);
        if (staff.isEmpty()) {
            return List.of();
        }
        List<UUID> userIds = staff.stream().map(TenantUserEntity::getId).toList();
        Map<UUID, AgentProfileEntity> profiles = profileRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.toMap(AgentProfileEntity::getUserId, Function.identity()));
        Map<UUID, AgentAvailabilityEntity> availabilities = availabilityRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.toMap(AgentAvailabilityEntity::getUserId, Function.identity()));
        Map<UUID, AgentWorkloadEntity> workloads = workloadRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.toMap(AgentWorkloadEntity::getUserId, Function.identity()));
        Map<UUID, AgentPresenceEntity> presences = presenceRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.toMap(AgentPresenceEntity::getUserId, Function.identity()));
        Map<UUID, List<AgentSkillEntity>> skillsByUser = skillRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.groupingBy(AgentSkillEntity::getUserId));

        Instant now = Instant.now();
        List<AgentRosterItemDto> roster = new ArrayList<>(staff.size());
        for (TenantUserEntity user : staff) {
            AgentProfileEntity profile = profiles.computeIfAbsent(user.getId(), id -> ensureProfile(user));
            AgentAvailabilityEntity avail = availabilities.computeIfAbsent(user.getId(), this::ensureAvailability);
            AgentWorkloadEntity load = workloads.computeIfAbsent(user.getId(), this::ensureWorkload);
            AgentPresenceEntity presence = presences.computeIfAbsent(user.getId(), this::ensurePresence);
            List<AgentSkillEntity> userSkills = skillsByUser.getOrDefault(user.getId(), List.of());
            if (userSkills.isEmpty()) {
                userSkills = List.of(ensureDefaultSkill(user.getId()));
            }
            roster.add(toRosterItem(user, profile, avail, load, presence, userSkills, now));
        }
        return roster;
    }

    @Transactional
    public AgentRosterItemDto getAgentRosterItem(UUID userId) {
        TenantUserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException("Agent user not found.", HttpStatus.NOT_FOUND));
        AgentProfileEntity profile = ensureProfile(user);
        AgentAvailabilityEntity avail = ensureAvailability(userId);
        AgentWorkloadEntity load = ensureWorkload(userId);
        AgentPresenceEntity presence = ensurePresence(userId);
        List<AgentSkillEntity> skills = skillRepository.findByUserIdOrderByPrimarySkillDescProficiencyLevelDesc(userId);
        if (skills.isEmpty()) {
            skills = List.of(ensureDefaultSkill(userId));
        }
        return toRosterItem(user, profile, avail, load, presence, skills, Instant.now());
    }

    @Transactional
    public AgentRosterItemDto updateAvailability(UUID userId, String statusRaw, String reason) {
        String normalized = statusRaw == null ? "" : statusRaw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_AVAILABILITY_STATES.contains(normalized)) {
            throw new ApiException(
                    "Invalid availability status. Allowed: AVAILABLE, BUSY, AWAY, OFFLINE.",
                    HttpStatus.BAD_REQUEST);
        }
        userRepository.findById(userId)
                .orElseThrow(() -> new ApiException("Agent user not found.", HttpStatus.NOT_FOUND));

        AgentAvailabilityEntity availability = ensureAvailability(userId);
        availability.setStatus(normalized);
        availability.setStatusReason(reason != null && !reason.isBlank() ? reason.trim() : null);
        availability.setLastStatusChangeAt(Instant.now());
        availabilityRepository.save(availability);

        AgentPresenceEntity presence = ensurePresence(userId);
        presence.setOnline(!"OFFLINE".equals(normalized));
        presence.setLastHeartbeatAt(Instant.now());
        presenceRepository.save(presence);

        return getAgentRosterItem(userId);
    }

    @Transactional
    public AgentRosterItemDto recordHeartbeat(UUID userId, String sessionId, Boolean online) {
        userRepository.findById(userId)
                .orElseThrow(() -> new ApiException("Agent user not found.", HttpStatus.NOT_FOUND));
        AgentPresenceEntity presence = ensurePresence(userId);
        presence.setOnline(online == null || online);
        presence.setLastHeartbeatAt(Instant.now());
        if (sessionId != null && !sessionId.isBlank()) {
            presence.setActiveSessionId(sessionId.trim());
        }
        presenceRepository.save(presence);
        return getAgentRosterItem(userId);
    }

    @Transactional
    public AgentRosterItemDto updateProfileAndSkills(UUID userId, UpdateAgentProfileRequest req) {
        TenantUserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException("Agent user not found.", HttpStatus.NOT_FOUND));
        AgentProfileEntity profile = ensureProfile(user);
        if (req.getMaxConcurrentTickets() != null) {
            if (req.getMaxConcurrentTickets() < 1 || req.getMaxConcurrentTickets() > 100) {
                throw new ApiException("maxConcurrentTickets must be between 1 and 100.", HttpStatus.BAD_REQUEST);
            }
            profile.setMaxConcurrentTickets(req.getMaxConcurrentTickets());
        }
        if (req.getMaxConcurrentConversations() != null) {
            if (req.getMaxConcurrentConversations() < 1 || req.getMaxConcurrentConversations() > 50) {
                throw new ApiException("maxConcurrentConversations must be between 1 and 50.", HttpStatus.BAD_REQUEST);
            }
            profile.setMaxConcurrentConversations(req.getMaxConcurrentConversations());
        }
        if (req.getShiftStartTime() != null && !req.getShiftStartTime().isBlank()) {
            LocalTime.parse(req.getShiftStartTime().trim());
            profile.setShiftStartTime(req.getShiftStartTime().trim());
        }
        if (req.getShiftEndTime() != null && !req.getShiftEndTime().isBlank()) {
            LocalTime.parse(req.getShiftEndTime().trim());
            profile.setShiftEndTime(req.getShiftEndTime().trim());
        }
        if (req.getTimezoneId() != null && !req.getTimezoneId().isBlank()) {
            ZoneId.of(req.getTimezoneId().trim());
            profile.setTimezoneId(req.getTimezoneId().trim());
        }
        if (req.getWorkingDays() != null && !req.getWorkingDays().isBlank()) {
            profile.setWorkingDays(req.getWorkingDays().trim().toUpperCase(Locale.ROOT));
        }
        if (req.getSupportedLanguages() != null && !req.getSupportedLanguages().isBlank()) {
            profile.setSupportedLanguages(req.getSupportedLanguages().trim().toLowerCase(Locale.ROOT));
        }
        if (req.getRoutingWeight() != null) {
            profile.setRoutingWeight(Math.max(1, Math.min(500, req.getRoutingWeight())));
        }
        if (req.getAutoAcceptEnabled() != null) {
            profile.setAutoAcceptEnabled(req.getAutoAcceptEnabled());
        }
        profileRepository.save(profile);

        if (req.getSkills() != null) {
            skillRepository.deleteByUserId(userId);
            skillRepository.flush();
            List<AgentSkillDto> cleaned = req.getSkills().stream()
                    .filter(s -> s.getSkillCode() != null && !s.getSkillCode().isBlank())
                    .toList();
            if (cleaned.isEmpty()) {
                ensureDefaultSkill(userId);
            } else {
                for (AgentSkillDto dto : cleaned) {
                    skillRepository.save(AgentSkillEntity.builder()
                            .userId(userId)
                            .skillCode(dto.getSkillCode().trim().toUpperCase(Locale.ROOT))
                            .proficiencyLevel(dto.getProficiencyLevel() != null
                                    ? Math.max(1, Math.min(5, dto.getProficiencyLevel()))
                                    : 3)
                            .primarySkill(Boolean.TRUE.equals(dto.getPrimarySkill()))
                            .build());
                }
            }
        }
        return getAgentRosterItem(userId);
    }

    public boolean isWithinShift(AgentProfileEntity profile, Instant instant) {
        if (profile == null) {
            return true;
        }
        try {
            ZoneId zone = ZoneId.of(profile.getTimezoneId() != null ? profile.getTimezoneId() : "UTC");
            ZonedDateTime zdt = instant.atZone(zone);
            String dayShort = shortDay(zdt.getDayOfWeek());
            String workingDays = profile.getWorkingDays() != null
                    ? profile.getWorkingDays().toUpperCase(Locale.ROOT)
                    : "MON,TUE,WED,THU,FRI,SAT,SUN";
            if (!workingDays.contains(dayShort)) {
                return false;
            }
            LocalTime start = LocalTime.parse(profile.getShiftStartTime() != null ? profile.getShiftStartTime() : "00:00");
            LocalTime end = LocalTime.parse(profile.getShiftEndTime() != null ? profile.getShiftEndTime() : "23:59");
            LocalTime current = zdt.toLocalTime();
            if (!end.isBefore(start)) {
                return !current.isBefore(start) && !current.isAfter(end);
            }
            // Overnight shift (e.g. 22:00 -> 06:00)
            return !current.isBefore(start) || !current.isAfter(end);
        } catch (Exception ex) {
            return true;
        }
    }

    public AgentProfileEntity ensureProfile(TenantUserEntity user) {
        return profileRepository.findByUserId(user.getId())
                .orElseGet(() -> profileRepository.save(AgentProfileEntity.builder()
                        .userId(user.getId())
                        .displayName(user.getFullName())
                        .maxConcurrentTickets(5)
                        .maxConcurrentConversations(3)
                        .shiftStartTime("00:00")
                        .shiftEndTime("23:59")
                        .timezoneId("UTC")
                        .workingDays("MON,TUE,WED,THU,FRI,SAT,SUN")
                        .supportedLanguages("en")
                        .routingWeight(100)
                        .autoAcceptEnabled(true)
                        .build()));
    }

    public AgentAvailabilityEntity ensureAvailability(UUID userId) {
        return availabilityRepository.findByUserId(userId)
                .orElseGet(() -> availabilityRepository.save(AgentAvailabilityEntity.builder()
                        .userId(userId)
                        .status("AVAILABLE")
                        .lastStatusChangeAt(Instant.now())
                        .build()));
    }

    public AgentWorkloadEntity ensureWorkload(UUID userId) {
        return workloadRepository.findByUserId(userId)
                .orElseGet(() -> workloadRepository.save(AgentWorkloadEntity.builder()
                        .userId(userId)
                        .activeTicketCount(0)
                        .activeConversationCount(0)
                        .roundRobinSeq(0L)
                        .build()));
    }

    public AgentPresenceEntity ensurePresence(UUID userId) {
        return presenceRepository.findByUserId(userId)
                .orElseGet(() -> presenceRepository.save(AgentPresenceEntity.builder()
                        .userId(userId)
                        .online(true)
                        .lastHeartbeatAt(Instant.now())
                        .build()));
    }

    private AgentSkillEntity ensureDefaultSkill(UUID userId) {
        return skillRepository.save(AgentSkillEntity.builder()
                .userId(userId)
                .skillCode("GENERAL")
                .proficiencyLevel(3)
                .primarySkill(true)
                .build());
    }

    private AgentRosterItemDto toRosterItem(
            TenantUserEntity user,
            AgentProfileEntity profile,
            AgentAvailabilityEntity avail,
            AgentWorkloadEntity load,
            AgentPresenceEntity presence,
            List<AgentSkillEntity> skills,
            Instant now) {
        boolean withinShift = isWithinShift(profile, now);
        boolean online = Boolean.TRUE.equals(presence.getOnline());
        boolean available = "AVAILABLE".equalsIgnoreCase(avail.getStatus());
        int activeTickets = load.getActiveTicketCount() != null ? load.getActiveTicketCount() : 0;
        int maxTickets = profile.getMaxConcurrentTickets() != null ? profile.getMaxConcurrentTickets() : 5;
        int activeConvs = load.getActiveConversationCount() != null ? load.getActiveConversationCount() : 0;
        int maxConvs = profile.getMaxConcurrentConversations() != null ? profile.getMaxConcurrentConversations() : 3;
        boolean eligible = online
                && available
                && withinShift
                && Boolean.TRUE.equals(profile.getAutoAcceptEnabled())
                && activeTickets < maxTickets;

        return AgentRosterItemDto.builder()
                .userId(user.getId())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .roleCode(user.getRoleCode())
                .availabilityStatus(avail.getStatus())
                .statusReason(avail.getStatusReason())
                .online(online)
                .lastHeartbeatAt(presence.getLastHeartbeatAt())
                .lastAssignedAt(load.getLastAssignedAt())
                .roundRobinSeq(load.getRoundRobinSeq() != null ? load.getRoundRobinSeq() : 0L)
                .activeTicketCount(activeTickets)
                .maxConcurrentTickets(maxTickets)
                .activeConversationCount(activeConvs)
                .maxConcurrentConversations(maxConvs)
                .shiftStartTime(profile.getShiftStartTime())
                .shiftEndTime(profile.getShiftEndTime())
                .timezoneId(profile.getTimezoneId())
                .workingDays(profile.getWorkingDays())
                .supportedLanguages(profile.getSupportedLanguages() != null ? profile.getSupportedLanguages() : "en")
                .withinShift(withinShift)
                .routingWeight(profile.getRoutingWeight() != null ? profile.getRoutingWeight() : 100)
                .autoAcceptEnabled(Boolean.TRUE.equals(profile.getAutoAcceptEnabled()))
                .eligibleForAutoRoute(eligible)
                .skills(skills.stream().map(s -> AgentSkillDto.builder()
                        .skillCode(s.getSkillCode())
                        .proficiencyLevel(s.getProficiencyLevel())
                        .primarySkill(Boolean.TRUE.equals(s.getPrimarySkill()))
                        .build()).toList())
                .build();
    }

    private String shortDay(DayOfWeek day) {
        return day.name().substring(0, 3);
    }
}
