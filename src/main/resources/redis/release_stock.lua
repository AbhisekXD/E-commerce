-- KEYS[1] = order key. Gives back what the order took; 0 when there is nothing to give back.
local raw = redis.call('GET', KEYS[1])
if not raw then return 0 end
for _, line in ipairs(cjson.decode(raw)) do
  -- A missing counter is reloaded from PostgreSQL. Creating it here would make up a wrong amount.
  if redis.call('EXISTS', line[1]) == 1 then redis.call('INCRBY', line[1], line[2]) end
end
redis.call('DEL', KEYS[1])
return 1
