import 'dart:ffi';

import 'package:ffi/ffi.dart';
import 'package:flutter/foundation.dart';
import 'package:win32/win32.dart';

import 'local_servers.dart';

/// A Windows job object that kills its processes when the app's last handle to it closes: when the
/// app quits, and also when it crashes or is ended in the Task Manager. Only the servers are put in
/// it: the updater's installer must outlive the app it replaces.
class WindowsProcessJob implements ProcessJob {
  HANDLE? _job;

  /// JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE.
  static const _killOnJobClose = 0x2000;

  /// What Windows expects of JOBOBJECT_EXTENDED_LIMIT_INFORMATION on x64: 144.
  @visibleForTesting
  static int get limitInformationSize => sizeOf<_ExtendedLimitInformation>();

  @override
  void adopt(int pid) {
    final job = _job ??= _create();
    if (job == null) {
      return;
    }
    final process = OpenProcess(PROCESS_SET_QUOTA | PROCESS_TERMINATE, false, pid).value;
    if (!process.isValid) {
      return;
    }
    try {
      AssignProcessToJobObject(job, process);
    } finally {
      process.close();
    }
  }

  /// Null when Windows refuses: the servers still run, and still stop on a normal quit.
  static HANDLE? _create() {
    final job = CreateJobObject(null, null).value;
    if (!job.isValid) {
      return null;
    }
    final limits = calloc<_ExtendedLimitInformation>();
    try {
      limits.ref.basic.limitFlags = _killOnJobClose;
      final set = SetInformationJobObject(job, JobObjectExtendedLimitInformation, limits.cast(),
          sizeOf<_ExtendedLimitInformation>());
      if (!set.value) {
        job.close();
        return null;
      }
      // Never closed: the handle goes when the app does, and the job's processes with it.
      return job;
    } finally {
      calloc.free(limits);
    }
  }
}

/// JOBOBJECT_BASIC_LIMIT_INFORMATION.
final class _BasicLimitInformation extends Struct {
  @Int64()
  external int perProcessUserTimeLimit;

  @Int64()
  external int perJobUserTimeLimit;

  @Uint32()
  external int limitFlags;

  @IntPtr()
  external int minimumWorkingSetSize;

  @IntPtr()
  external int maximumWorkingSetSize;

  @Uint32()
  external int activeProcessLimit;

  @IntPtr()
  external int affinity;

  @Uint32()
  external int priorityClass;

  @Uint32()
  external int schedulingClass;
}

/// IO_COUNTERS.
final class _IoCounters extends Struct {
  @Uint64()
  external int readOperationCount;

  @Uint64()
  external int writeOperationCount;

  @Uint64()
  external int otherOperationCount;

  @Uint64()
  external int readTransferCount;

  @Uint64()
  external int writeTransferCount;

  @Uint64()
  external int otherTransferCount;
}

/// JOBOBJECT_EXTENDED_LIMIT_INFORMATION: 144 bytes on x64, the size SetInformationJobObject checks.
final class _ExtendedLimitInformation extends Struct {
  external _BasicLimitInformation basic;

  external _IoCounters ioInfo;

  @IntPtr()
  external int processMemoryLimit;

  @IntPtr()
  external int jobMemoryLimit;

  @IntPtr()
  external int peakProcessMemoryUsed;

  @IntPtr()
  external int peakJobMemoryUsed;
}
