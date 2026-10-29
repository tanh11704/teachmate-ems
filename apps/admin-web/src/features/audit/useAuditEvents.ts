import { ApiError } from "@teachmate/api-client";
import { useCallback, useEffect, useRef, useState } from "react";
import {
  listAuditEvents,
  listRoles,
  type AccessControlAuditEvent,
  type RoleDefinition,
} from "../rbac/api";
import { messageOf } from "./presentation";

export function useAuditEvents(token: string) {
  const [items, setItems] = useState<AccessControlAuditEvent[]>([]);
  const [roles, setRoles] = useState<RoleDefinition[]>([]);
  const [roleCode, setRoleCode] = useState("");
  const [filter, setFilter] = useState("");
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState("");
  const [rolesError, setRolesError] = useState("");
  const [loadMoreError, setLoadMoreError] = useState("");
  const [forbidden, setForbidden] = useState(false);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);
  const generation = useRef(0);
  const pending = useRef(false);
  const failure = useCallback((reason: unknown) => {
    if (reason instanceof ApiError && reason.status === 403) setForbidden(true);
    else setError(messageOf(reason));
  }, []);

  useEffect(() => {
    let active = true;
    setRoles([]);
    setRolesError("");
    void listRoles(token)
      .then((values) => {
        if (active) setRoles(values);
      })
      .catch(() => {
        if (active)
          setRolesError("Không tải được danh sách vai trò. Vui lòng tải lại trang để thử lại.");
      });
    return () => {
      active = false;
    };
  }, [token]);

  useEffect(() => {
    const current = ++generation.current;
    pending.current = false;
    setItems([]);
    setNextCursor(null);
    setLoading(true);
    setLoadingMore(false);
    setError("");
    setLoadMoreError("");
    setForbidden(false);
    void listAuditEvents(token, { roleCode: filter, limit: 20 })
      .then((page) => {
        if (generation.current === current) {
          setItems(page.items);
          setNextCursor(page.hasMore ? page.nextCursor : null);
        }
      })
      .catch((reason: unknown) => {
        if (generation.current === current) failure(reason);
      })
      .finally(() => {
        if (generation.current === current) setLoading(false);
      });
    return () => {
      generation.current++;
    };
  }, [token, filter, revision, failure]);

  async function loadMore() {
    if (!nextCursor || pending.current || loading) return;
    const current = generation.current;
    pending.current = true;
    setLoadingMore(true);
    setLoadMoreError("");
    try {
      const page = await listAuditEvents(token, {
        roleCode: filter,
        cursor: nextCursor,
        limit: 20,
      });
      if (current === generation.current) {
        setItems((previous) => [...previous, ...page.items]);
        setNextCursor(page.hasMore ? page.nextCursor : null);
      }
    } catch (reason) {
      if (current === generation.current) {
        if (reason instanceof ApiError && reason.status === 403) setForbidden(true);
        else setLoadMoreError(messageOf(reason));
      }
    } finally {
      if (current === generation.current) {
        pending.current = false;
        setLoadingMore(false);
      }
    }
  }
  function applyFilters() {
    setFilter(roleCode);
    setRevision((value) => value + 1);
  }
  return {
    items,
    roles,
    roleCode,
    setRoleCode,
    loading,
    loadingMore,
    error,
    rolesError,
    loadMoreError,
    forbidden,
    hasMore: nextCursor !== null,
    applyFilters,
    loadMore,
  };
}
