package com.manacommunity.iot.security;

import com.manacommunity.common.exception.UnauthorizedActionException;
import com.manacommunity.common.user.model.AppUser;
import com.manacommunity.common.user.security.UserPrincipal;
import org.springframework.security.core.GrantedAuthority;

import java.util.Locale;
import java.util.Set;

/**
 * Tenant, role and unit-ownership checks for IoT endpoints.
 *
 * <p>The community always comes from the authenticated principal. A client-supplied
 * community id is only honoured for SUPER_ADMIN; for anyone else it must match.
 */
public final class IotAccessGuard {

    private static final Set<String> MANAGER_ROLES = Set.of(
            "FM", "FACILITY_MANAGER", "COMMUNITY_ADMIN", "ADMIN", "SUPER_ADMIN");

    private IotAccessGuard() {}

    public static Long resolveCommunityId(UserPrincipal principal, Long requestedCommunityId) {
        requireAuthenticated(principal);
        if (requestedCommunityId != null && isSuperAdmin(principal)) {
            return requestedCommunityId;
        }
        Long own = principal.getCommunityId();
        if (own == null) {
            throw new UnauthorizedActionException("Community context required");
        }
        if (requestedCommunityId != null && !own.equals(requestedCommunityId)) {
            throw new UnauthorizedActionException("Access denied: cross-community request rejected");
        }
        return own;
    }

    public static void assertSameCommunity(UserPrincipal principal, Long recordCommunityId, String entityName) {
        requireAuthenticated(principal);
        if (isSuperAdmin(principal)) return;
        Long own = principal.getCommunityId();
        if (own == null || !own.equals(recordCommunityId)) {
            throw new UnauthorizedActionException("Access denied: " + entityName + " belongs to another community");
        }
    }

    public static void assertManager(UserPrincipal principal) {
        requireAuthenticated(principal);
        if (!isManager(principal)) {
            throw new UnauthorizedActionException("Access denied: facility manager or admin role required");
        }
    }

    /** Managers may see any unit in their community; everyone else only their own. */
    public static void assertManagerOrOwnUnit(UserPrincipal principal, String unitNumber, String blockName) {
        requireAuthenticated(principal);
        if (!isManager(principal) && !isOwnUnit(principal.getUser(), unitNumber, blockName)) {
            throw new UnauthorizedActionException("Access denied: meter belongs to another unit");
        }
    }

    public static boolean isManager(UserPrincipal principal) {
        return MANAGER_ROLES.stream().anyMatch(role -> hasRole(principal, role));
    }

    public static boolean isSuperAdmin(UserPrincipal principal) {
        return hasRole(principal, "SUPER_ADMIN");
    }

    private static boolean isOwnUnit(AppUser user, String unitNumber, String blockName) {
        String unit = normalize(unitNumber);
        String flat = user == null ? "" : normalize(user.getFlatNo());
        if (unit.isEmpty() || flat.isEmpty()) return false;

        String userBlock = normalize(user.getBlock());
        String userTower = normalize(user.getTower());
        String meterBlock = normalize(blockName);

        // "A-101" stored in full on the meter.
        if ((!userBlock.isEmpty() && unit.equals(userBlock + flat))
                || (!userTower.isEmpty() && unit.equals(userTower + flat))) {
            return true;
        }
        // Same flat number: a block recorded on the meter must be the user's block or tower.
        return unit.equals(flat)
                && (meterBlock.isEmpty() || meterBlock.equals(userBlock) || meterBlock.equals(userTower));
    }

    private static String normalize(String value) {
        return value == null ? "" : value.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
    }

    private static void requireAuthenticated(UserPrincipal principal) {
        if (principal == null) {
            throw new UnauthorizedActionException("Authentication required");
        }
    }

    /** Only ROLE_ authorities count, so a permission key can never be mistaken for a role. */
    private static boolean hasRole(UserPrincipal principal, String role) {
        if (principal == null || principal.getAuthorities() == null) return false;
        for (GrantedAuthority authority : principal.getAuthorities()) {
            if (("ROLE_" + role).equalsIgnoreCase(authority.getAuthority())) return true;
        }
        return false;
    }
}
