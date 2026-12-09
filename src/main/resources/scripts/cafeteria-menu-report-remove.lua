-- KEYS와 ARGV[1], ARGV[2]는 cafeteria-menu-report-add.lua와 같다.
if redis.call('SREM', KEYS[1], ARGV[1]) == 0 then
    return tonumber(redis.call('HGET', KEYS[2], ARGV[2]) or 0)
end
redis.call('SREM', KEYS[3], ARGV[2])
local count = redis.call('HINCRBY', KEYS[2], ARGV[2], -1)
if count <= 0 then
    redis.call('HDEL', KEYS[2], ARGV[2])
    count = 0
end
return count
