package rw.misic.parkingmanager.filemanager.service.common;

import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.filemanager.config.FileManagerProperties;
import rw.misic.parkingmanager.filemanager.models.common.FileVisibility;
import rw.misic.parkingmanager.filemanager.models.database.parking_manager.FileAsset;
import rw.misic.parkingmanager.identity_util.SessionLite;

/**
 * Evaluates {@code filemanager.access.rules} against the caller + asset to decide reads.
 *
 * <p>Writes (edit / delete) are owner-only unless the caller's rule has
 * {@code allowAnyPrivate=true} (admin). Reads honour the full matrix.
 */
@Component
public class AccessMatrixResolver {

    private final FileManagerProperties props;

    public AccessMatrixResolver(FileManagerProperties props) {
        this.props = props;
    }

    public boolean canRead(SessionLite session, FileAsset asset) {
        if (asset == null || asset.getDeletedAt() != null) return false;
        FileManagerProperties.Rule rule = ruleFor(session);
        if (rule == null) return false;
        if (asset.getVisibility() == FileVisibility.PUBLIC) {
            return rule.isAllowPublic();
        }
        // PRIVATE
        if (rule.isAllowAnyPrivate()) return true;
        if (rule.isAllowOwn() && session != null
                && session.userId() != null
                && session.userId().equals(asset.getOwnerUserId())) {
            return true;
        }
        return false;
    }

    public boolean canWrite(SessionLite session, FileAsset asset) {
        if (asset == null || asset.getDeletedAt() != null) return false;
        if (session == null || session.userId() == null) return false;
        if (session.userId().equals(asset.getOwnerUserId())) return true;
        FileManagerProperties.Rule rule = ruleFor(session);
        return rule != null && rule.isAllowAnyPrivate();
    }

    private FileManagerProperties.Rule ruleFor(SessionLite session) {
        Integer roleId = session == null ? null : session.roleId();
        FileManagerProperties.Rule match = null;
        FileManagerProperties.Rule fallback = null;
        for (FileManagerProperties.Rule r : props.getAccess().getRules()) {
            if (r.getRoleId() == null && roleId == null) {
                match = r;
                break;
            }
            if (r.getRoleId() == null) {
                fallback = r;
                continue;
            }
            if (roleId != null && r.getRoleId().equals(roleId)) {
                match = r;
                break;
            }
        }
        return match != null ? match : (session == null ? fallback : null);
    }
}
