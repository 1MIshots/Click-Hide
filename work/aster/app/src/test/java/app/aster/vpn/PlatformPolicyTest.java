package app.aster.vpn;

import android.app.Instrumentation;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.XmlResourceParser;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.security.NetworkSecurityPolicy;
import java.io.File;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

public final class PlatformPolicyTest extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context context = getTargetContext();
            checkRules(context);
            NetworkSecurityPolicy network = NetworkSecurityPolicy.getInstance();
            require(!network.isCleartextTrafficPermitted()
                    && !network.isCleartextTrafficPermitted("updates.click-hide.ru"),
                    "Cleartext policy is enabled");

            JobScheduler scheduler = context.getSystemService(JobScheduler.class);
            int jobId = 51926;
            try {
                JobInfo delayed = new JobInfo.Builder(jobId, new ComponentName(context, UpdateJob.class))
                        .setPersisted(true).setMinimumLatency(86400000).build();
                require(scheduler.schedule(delayed) == JobScheduler.RESULT_SUCCESS
                        && scheduler.getPendingJob(jobId).isPersisted(), "Persisted job unavailable");
            } finally {
                scheduler.cancel(jobId);
            }

            JSONObject binding = ClientIdentity.binding(context);
            require(binding != null && ClientIdentity.restoreBinding(context, binding),
                    "Same-device identity binding was rejected");
            binding.put("scope", "fixture-other-device");
            require(!ClientIdentity.restoreBinding(context, binding), "Foreign identity binding was accepted");

            File input = File.createTempFile("backup-input-", ".fixture", context.getCacheDir());
            File target = File.createTempFile("backup-target-", ".fixture", context.getCacheDir());
            try {
                Files.write(input.toPath(), new byte[]{1, 2, 3});
                Files.write(target.toPath(), new byte[]{42});
                ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY);
                new IdentityBackupAgent().onRestoreFile(descriptor, 3, target, 1, 0600, 0);
                require(java.util.Arrays.equals(Files.readAllBytes(target.toPath()), new byte[]{42}),
                        "Full restore replaced a file");
            } finally {
                input.delete();
                target.delete();
            }

            result.putString("stream", String.join("\n",
                    "PASS cloud and device-transfer rule domains excluded",
                    "PASS Android network stack blocks cleartext",
                    "PASS Android accepts persisted jobs",
                    "PASS same-device HWID binding and foreign rejection",
                    "PASS full restore ignores file payload",
                    "PASSED 5 platform policy checks", ""));
            finish(-1, result);
        } catch (Exception failure) {
            result.putString("stream", "FAILED " + android.util.Log.getStackTraceString(failure));
            finish(1, result);
        }
    }

    private static void checkRules(Context context) throws Exception {
        Set<String> expected = Set.of("root", "file", "database", "sharedpref", "external",
                "device_root", "device_file", "device_database", "device_sharedpref");
        Set<String> cloud = new HashSet<>(), device = new HashSet<>();
        Set<String> section = null;
        try (XmlResourceParser xml = context.getResources().getXml(R.xml.data_extraction_rules)) {
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.getEventType() != XmlPullParser.START_TAG) continue;
                switch (xml.getName()) {
                    case "data-extraction-rules": break;
                    case "cloud-backup": section = cloud; break;
                    case "device-transfer": section = device; break;
                    case "exclude":
                        require(section != null && ".".equals(xml.getAttributeValue(null, "path")),
                                "Incomplete exclusion");
                        section.add(xml.getAttributeValue(null, "domain"));
                        break;
                    default: throw new IllegalStateException("Unexpected backup rule");
                }
            }
        }
        require(expected.equals(cloud) && expected.equals(device), "Missing backup domain exclusions");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
